# Minimal stdlib backend for xyperota.
# Health works immediately; owner-auth, queue and download endpoints
# return 503 until required secrets are set in the environment.
# Never commit real secrets to this repo.
# Env: PORT, HOST, OWNER_EMAIL, OWNER_PASSWORD_HASH, OWNER_API_TOKEN,
#      SUPABASE_URL, SUPABASE_SERVICE_ROLE_KEY
import hmac
import json
import os
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from urllib.parse import urlparse

HOST = os.environ.get('HOST', '0.0.0.0')
PORT = int(os.environ.get('PORT', '8000'))
REQUIRED = ('OWNER_EMAIL', 'OWNER_PASSWORD_HASH', 'OWNER_API_TOKEN',
            'SUPABASE_URL', 'SUPABASE_SERVICE_ROLE_KEY')

def missing():
    return [n for n in REQUIRED if not os.environ.get(n)]

class Handler(BaseHTTPRequestHandler):
    server_version = 'xyperota-backend/0.1'
    def send_json(self, status, payload):
        body = json.dumps(payload).encode()
        self.send_response(status)
        self.send_header('Content-Type', 'application/json')
        self.send_header('Content-Length', str(len(body)))
        self.end_headers()
        self.wfile.write(body)
    def guarded(self):
        miss = missing()
        if miss:
            self.send_json(503, {'error': 'service_not_configured',
                'detail': 'Required secrets are not set.',
                'missing_env_vars': miss})
            return
        expected = os.environ.get('OWNER_API_TOKEN', '')
        header = self.headers.get('Authorization', '')
        supplied = header[7:] if header.startswith('Bearer ') else ''
        if not expected or not hmac.compare_digest(supplied, expected):
            self.send_json(401, {'error': 'unauthorised'})
            return
        self.send_json(503, {'error': 'not_implemented',
            'detail': 'Placeholder pending implementation.'})
    def do_GET(self):
        path = urlparse(self.path).path.rstrip('/') or '/'
        if path in ('/', '/health', '/api/health'):
            self.send_json(200, {'status': 'ok',
                'service': 'xyperota-backend',
                'configured': not missing()})
        elif path in ('/queue', '/api/queue', '/download', '/api/download'):
            self.guarded()
        else:
            self.send_json(404, {'error': 'not_found', 'path': path})
    def do_POST(self):
        path = urlparse(self.path).path.rstrip('/') or '/'
        length = int(self.headers.get('Content-Length') or 0)
        if length:
            self.rfile.read(length)
        if path in ('/queue', '/api/queue', '/download', '/api/download',
                    '/auth/login', '/api/auth/login'):
            self.guarded()
        else:
            self.send_json(404, {'error': 'not_found', 'path': path})

def main():
    server = ThreadingHTTPServer((HOST, PORT), Handler)
    print('xyperota-backend listening on %s:%s' % (HOST, PORT), flush=True)
    if missing():
        print('Warning: missing env vars: ' + ', '.join(missing()), flush=True)
    try:
        server.serve_forever()
    except KeyboardInterrupt:
        pass
    finally:
        server.server_close()

if __name__ == '__main__':
    main()
