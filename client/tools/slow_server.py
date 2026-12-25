"""Local timeout demonstration. Never reads or forwards credentials."""
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from time import sleep


class SlowHandler(BaseHTTPRequestHandler):
    def respond(self):
        sleep(16)
        self.send_response(504)
        self.end_headers()

    do_GET = do_POST = do_PUT = do_DELETE = respond


if __name__ == "__main__":
    print("Тест задержки на 127.0.0.1:18081. Для остановки нажмите Ctrl+C.")
    with ThreadingHTTPServer(("127.0.0.1", 18081), SlowHandler) as server:
        server.serve_forever()
