import json
import os

import requests
from google.auth.transport.requests import Request
from google.oauth2 import service_account

info = json.loads(os.environ["FCM_SERVICE_ACCOUNT"])
creds = service_account.Credentials.from_service_account_info(
    info, scopes=["https://www.googleapis.com/auth/firebase.messaging"]
)
creds.refresh(Request())

project_id = info["project_id"]
title = os.environ.get("FCM_TITLE", "تجربة")
body = os.environ["FCM_MESSAGE"]

payload = {
    "message": {
        "topic": "all",
        "notification": {"title": title, "body": body},
        "android": {
            "priority": "high",
            "notification": {"channel_id": "tajriba_updates"},
        },
    }
}

response = requests.post(
    f"https://fcm.googleapis.com/v1/projects/{project_id}/messages:send",
    headers={"Authorization": f"Bearer {creds.token}"},
    json=payload,
    timeout=30,
)
print(response.status_code, response.text)
response.raise_for_status()
