"""Expose local Artemis queue depth and the customs WSDL reachability to Prometheus."""
import base64
import json
import os
import re
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from urllib.error import URLError
from urllib.request import Request, urlopen

QUEUES = {"inventory.intake", "stockpro.notification-events", "stockpro.notification-refresh", "DLQ"}
JMX_QUEUES = "org.apache.activemq.artemis:broker=*,component=addresses,address=*,subcomponent=queues,routing-type=*,queue=*"


def queue_depth():
    credentials = os.environ["ARTEMIS_USER"] + ":" + os.environ["ARTEMIS_PASSWORD"]
    basic = base64.b64encode(credentials.encode()).decode()
    request = Request(
        "http://artemis:8161/console/jolokia",
        data=json.dumps({"type": "read", "mbean": JMX_QUEUES, "attribute": "MessageCount"}).encode(),
        headers={"Authorization": "Basic " + basic, "Content-Type": "application/json", "Origin": "http://artemis:8161"},
    )
    with urlopen(request, timeout=3) as response:
        result = json.load(response)
    if result["status"] != 200:
        raise ValueError("Jolokia read failed")
    for mbean, values in result["value"].items():
        match = re.search(r'(?:^|,)queue="([^"]+)"', mbean)
        if match and match[1] in QUEUES:
            yield match[1], int(values["MessageCount"])


def reachable(url):
    try:
        with urlopen(url, timeout=2) as response:
            return int(response.status == 200)
    except (OSError, URLError):
        return 0


class Metrics(BaseHTTPRequestHandler):
    def do_GET(self):
        if self.path != "/metrics":
            self.send_error(404)
            return
        lines = []
        try:
            queues = list(queue_depth())
        except (OSError, URLError, ValueError, TypeError, KeyError):
            queues = None
        lines.extend(("# TYPE stockpro_dependency_up gauge",
                      f'stockpro_dependency_up{{service="artemis"}} {int(queues is not None)}',
                      f'stockpro_dependency_up{{service="douane-soap"}} {reachable("http://douane-soap:8085/services/customs?wsdl")}'))
        if queues is not None:
            lines.append("# TYPE stockpro_jms_queue_messages gauge")
            lines.extend(f'stockpro_jms_queue_messages{{queue="{name}"}} {depth}' for name, depth in queues)
        payload = ("\n".join(lines) + "\n").encode()
        self.send_response(200)
        self.send_header("Content-Type", "text/plain; version=0.0.4; charset=utf-8")
        self.send_header("Content-Length", str(len(payload)))
        self.end_headers()
        self.wfile.write(payload)


if __name__ == "__main__":
    ThreadingHTTPServer(("0.0.0.0", 9109), Metrics).serve_forever()
