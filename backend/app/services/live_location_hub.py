from collections import defaultdict
import uuid

from fastapi import WebSocket


class LiveLocationHub:
    """In-memory WebSocket room broadcaster for real-time rider coordinates per ride."""

    def __init__(self) -> None:
        self._rooms: dict[uuid.UUID, set[WebSocket]] = defaultdict(set)

    async def connect(self, ride_id: uuid.UUID, websocket: WebSocket) -> None:
        await websocket.accept()
        self._rooms[ride_id].add(websocket)

    def disconnect(self, ride_id: uuid.UUID, websocket: WebSocket) -> None:
        room = self._rooms.get(ride_id)
        if not room:
            return
        room.discard(websocket)
        if not room:
            self._rooms.pop(ride_id, None)

    async def broadcast(self, ride_id: uuid.UUID, payload: dict) -> None:
        room = self._rooms.get(ride_id)
        if not room:
            return
        dead: list[WebSocket] = []
        for ws in list(room):
            try:
                await ws.send_json(payload)
            except Exception:
                dead.append(ws)
        for ws in dead:
            self.disconnect(ride_id, ws)


live_location_hub = LiveLocationHub()
