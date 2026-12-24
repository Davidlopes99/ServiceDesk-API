"""Loopback-only TLS terminator for browser tests of Secure cookies."""
import argparse
import http.client
import ssl
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

parser = argparse.ArgumentParser()
parser.add_argument("--port", type=int, required=True)
parser.add_argument("--upstream", type=int, required=True)
parser.add_argument("--cert", required=True)
parser.add_argument("--key", required=True)
args = parser.parse_args()
hop = {"connection", "transfer-encoding", "content-length", "keep-alive", "proxy-connection"}


class Proxy(BaseHTTPRequestHandler):
    def relay(self):
        length = int(self.headers.get("Content-Length", "0"))
        body = self.rfile.read(length) if length else None
        headers = {key: value for key, value in self.headers.items() if key.lower() not in hop}
        headers["X-Forwarded-Proto"] = "https"
        upstream = http.client.HTTPConnection("127.0.0.1", args.upstream, timeout=180)
        try:
            upstream.request(self.command, self.path, body, headers)
            result = upstream.getresponse()
            data = result.read()
            self.send_response(result.status)
            for key, value in result.getheaders():
                if key.lower() not in hop:
                    self.send_header(key, value)
            self.send_header("Content-Length", str(len(data)))
            self.end_headers()
            self.wfile.write(data)
        finally:
            upstream.close()

    do_GET = relay
    do_POST = relay


server = ThreadingHTTPServer(("127.0.0.1", args.port), Proxy)
context = ssl.SSLContext(ssl.PROTOCOL_TLS_SERVER)
context.load_cert_chain(args.cert, args.key)
server.socket = context.wrap_socket(server.socket, server_side=True)
server.serve_forever()
