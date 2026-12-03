package ru.zaglotus.platform

import kotlinx.coroutines.*
import kotlinx.coroutines.future.await
import org.apache.kafka.clients.admin.Admin
import org.apache.kafka.clients.admin.NewTopic
import org.apache.kafka.clients.consumer.ConsumerConfig
import org.apache.kafka.clients.consumer.KafkaConsumer
import org.apache.kafka.clients.producer.KafkaProducer
import org.apache.kafka.clients.producer.ProducerRecord
import org.apache.kafka.common.errors.TopicExistsException
import org.apache.kafka.common.errors.WakeupException
import org.apache.kafka.common.serialization.StringDeserializer
import org.apache.kafka.common.serialization.StringSerializer
import org.slf4j.LoggerFactory
import java.time.Duration
import java.util.concurrent.CompletableFuture
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

suspend fun ensureTopics(bootstrap: String) = withContext(Dispatchers.IO) {
    Admin.create(mapOf("bootstrap.servers" to bootstrap, "request.timeout.ms" to "3000", "default.api.timeout.ms" to "5000")).use {
        try {
            it.createTopics(listOf(NewTopic(EVENTS_TOPIC, 3, 1.toShort()), NewTopic(DEAD_LETTER_TOPIC, 3, 1.toShort())))
                .all().get(6, TimeUnit.SECONDS)
        } catch (error: java.util.concurrent.ExecutionException) {
            if (error.cause !is TopicExistsException) throw error
        }
    }
}

class EventProducer(bootstrap: String) {
    private val producer = KafkaProducer(
        mapOf(
            "bootstrap.servers" to bootstrap,
            "acks" to "all",
            "enable.idempotence" to "true",
            "max.block.ms" to "1000",
            "request.timeout.ms" to "3000",
            "delivery.timeout.ms" to "5000",
        ),
        StringSerializer(),
        StringSerializer(),
    )

    suspend fun send(topic: String, key: String, payload: String) = withContext(Dispatchers.IO) {
        val result = CompletableFuture<Unit>()
        producer.send(ProducerRecord(topic, key, payload)) { _, error ->
            if (error == null) result.complete(Unit) else result.completeExceptionally(error)
        }
        result.await()
    }

    suspend fun close() = withContext(Dispatchers.IO) { producer.close(Duration.ofSeconds(5)) }
}

class OutboxPublisher(private val database: Database, private val bootstrap: String) : BackgroundWorker {
    private val logger = LoggerFactory.getLogger(javaClass)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO + CoroutineName("outbox"))
    private val producer = EventProducer(bootstrap)
    private val jobs = mutableListOf<Job>()

    override suspend fun start() {
        jobs += scope.launch {
            while (isActive) {
                try {
                    ensureTopics(bootstrap)
                    break
                } catch (error: CancellationException) {
                    throw error
                } catch (error: Exception) {
                    logger.warn("Kafka not ready, retrying topic setup: {}", error.javaClass.simpleName)
                    delay(1000)
                }
            }
            while (isActive) {
                try {
                    publishOnce()
                    delay(200)
                } catch (error: CancellationException) {
                    throw error
                } catch (error: Exception) {
                    logger.warn("Outbox delivery failed; persisted events will be retried: {}", error.javaClass.simpleName)
                    delay(1000)
                }
            }
        }
    }

    suspend fun publishOnce() {
        database.transaction {
            val pending = query(
                "SELECT id, user_id, payload FROM outbox WHERE published_at IS NULL ORDER BY created_at, id LIMIT 20 FOR UPDATE SKIP LOCKED",
            ) { Triple(it.uuid("id"), it.uuid("user_id"), it.string("payload")) }
            pending.forEach { (id, userId, payload) ->
                producer.send(EVENTS_TOPIC, userId.toString(), payload)
                update("UPDATE outbox SET published_at = now() WHERE id = $1", id)
                logger.info("Outbox event published: eventId={}", id)
            }
        }
    }

    override suspend fun stop() {
        scope.cancel()
        jobs.joinAll()
        producer.close()
    }
}

class EventConsumer(bootstrap: String, group: String, private val handler: suspend (BusinessEvent) -> Unit) : BackgroundWorker {
    private val logger = LoggerFactory.getLogger(javaClass)
    private val dispatcher = Executors.newSingleThreadExecutor { Thread(it, "kafka-$group") }.asCoroutineDispatcher()
    private val scope = CoroutineScope(SupervisorJob() + dispatcher)
    private val consumer = KafkaConsumer(
        mapOf(
            ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG to bootstrap,
            ConsumerConfig.GROUP_ID_CONFIG to group,
            ConsumerConfig.ENABLE_AUTO_COMMIT_CONFIG to "false",
            ConsumerConfig.AUTO_OFFSET_RESET_CONFIG to "earliest",
            ConsumerConfig.MAX_POLL_RECORDS_CONFIG to "1",
            ConsumerConfig.DEFAULT_API_TIMEOUT_MS_CONFIG to "5000",
            ConsumerConfig.REQUEST_TIMEOUT_MS_CONFIG to "5000",
        ),
        StringDeserializer(),
        StringDeserializer(),
    )
    private val producer = EventProducer(bootstrap)
    private val jobs = mutableListOf<Job>()

    override suspend fun start() {
        jobs += scope.launch {
            consumer.subscribe(listOf(EVENTS_TOPIC))
            try {
                while (isActive) {
                    val records = try {
                        consumer.poll(Duration.ofMillis(200))
                    } catch (error: WakeupException) {
                        throw error
                    } catch (error: org.apache.kafka.common.KafkaException) {
                        logger.warn("Kafka poll failed, will retry: {}", error.javaClass.simpleName)
                        delay(1000)
                        continue
                    }
                    for (record in records) {
                        try {
                            try {
                                val event = try {
                                    eventJson.decodeFromString<BusinessEvent>(record.value()).also {
                                        require(it.version == 1)
                                        uuid(it.id)
                                        uuid(it.userId)
                                        uuid(it.subjectId)
                                    }
                                } catch (error: Exception) {
                                    throw ValidationError("Invalid event: ${error.javaClass.simpleName}")
                                }
                                handler(event)
                            } catch (error: ValidationError) {
                                producer.send(DEAD_LETTER_TOPIC, record.key() ?: "invalid", record.value())
                                logger.error("Invalid event moved to dead letter topic: {}", error.message)
                            }
                            consumer.commitSync()
                        } catch (error: CancellationException) {
                            throw error
                        } catch (error: Exception) {
                            consumer.seek(org.apache.kafka.common.TopicPartition(record.topic(), record.partition()), record.offset())
                            logger.warn("Event processing failed, will retry: {}", error.javaClass.simpleName)
                            delay(1000)
                        }
                    }
                }
            } catch (_: WakeupException) {
                if (currentCoroutineContext().isActive) throw DependencyError("Kafka consumer interrupted")
            } finally {
                consumer.close(Duration.ofSeconds(5))
            }
        }
    }

    override suspend fun stop() {
        scope.cancel()
        consumer.wakeup()
        jobs.joinAll()
        producer.close()
        dispatcher.close()
    }
}
