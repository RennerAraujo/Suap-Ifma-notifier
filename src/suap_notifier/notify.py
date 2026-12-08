from __future__ import annotations

import logging
import os

import httpx
import keyring

log = logging.getLogger(__name__)

# ntfy config is stored in the same keyring service as the credentials
KEYRING_SERVICE = "suap-notifier"
KEYRING_TOPIC_ENTRY = "ntfy_topic"
KEYRING_SERVER_ENTRY = "ntfy_server"
DEFAULT_SERVER = "https://ntfy.sh"
MAX_LINES = 12


def save_config(topic: str, server: str = DEFAULT_SERVER) -> None:
    keyring.set_password(KEYRING_SERVICE, KEYRING_TOPIC_ENTRY, topic)
    keyring.set_password(KEYRING_SERVICE, KEYRING_SERVER_ENTRY, server.rstrip("/"))


def forget_config() -> None:
    for entry in (KEYRING_TOPIC_ENTRY, KEYRING_SERVER_ENTRY):
        if keyring.get_password(KEYRING_SERVICE, entry) is not None:
            keyring.delete_password(KEYRING_SERVICE, entry)


def config() -> tuple[str, str] | None:
    """Returns (server, topic), from env vars first then keyring, or None when no topic is set."""
    server = (
        os.environ.get("SUAP_NTFY_SERVER")
        or keyring.get_password(KEYRING_SERVICE, KEYRING_SERVER_ENTRY)
        or DEFAULT_SERVER
    )
    topic = os.environ.get("SUAP_NTFY_TOPIC") or keyring.get_password(KEYRING_SERVICE, KEYRING_TOPIC_ENTRY)
    if not topic:
        return None
    return server.rstrip("/"), topic


def show(title: str, lines: list[str], url: str | None = None) -> bool:
    if len(lines) > MAX_LINES:
        lines = lines[: MAX_LINES - 1] + [f"e mais {len(lines) - MAX_LINES + 1}..."]
    body = "\n".join(lines)
    log.info("notification: %s | %s", title, body.replace("\n", " | "))

    cfg = config()
    if cfg is None:
        # Nothing to send to yet; keep the message in the log and print it when run from a console
        log.error("ntfy não configurado (rode: python -m suap_notifier setup); notificação não enviada")
        print(f"[{title}]\n{body}")
        return False
    server, topic = cfg

    # JSON publishing keeps UTF-8 (ç, õ, ã...) intact — HTTP headers would mangle the accents
    payload: dict[str, object] = {"topic": topic, "title": title, "message": body, "tags": ["mortar_board"]}
    if url:
        payload["click"] = url
    try:
        response = httpx.post(server, json=payload, timeout=30)
        response.raise_for_status()
    except httpx.HTTPError as exc:
        log.error("falha ao enviar notificação ao ntfy (%s): %s", server, exc)
        return False
    return True
