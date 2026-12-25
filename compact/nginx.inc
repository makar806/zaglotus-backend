location = /zaglotus/ready {
    proxy_pass http://127.0.0.1:18581/ready;
}
location ^~ /zaglotus/api/v1/ {
    client_max_body_size 48k;
    limit_req zone=zaglotus_api burst=40 nodelay;
    limit_req_status 429;
    proxy_pass http://127.0.0.1:18581/api/v1/;
}
location = /zaglotus/Zaglotus.apk {
    alias /opt/zaglotus/Zaglotus.apk;
    default_type application/vnd.android.package-archive;
    add_header Content-Disposition 'attachment; filename="Zaglotus.apk"';
    add_header Cache-Control "no-store";
}
