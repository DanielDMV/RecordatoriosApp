import json
import sqlite3
import uuid
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path
from urllib.parse import unquote, urlsplit

DB_PATH = Path(__file__).resolve().parent / "recordatorios_api.db"
HOST = "127.0.0.1"
PORT = 8765


def conectar():
    conexion = sqlite3.connect(DB_PATH, timeout=10)
    conexion.row_factory = sqlite3.Row
    return conexion


def inicializar():
    with conectar() as db:
        db.execute("""
            CREATE TABLE IF NOT EXISTS recordatorios (
                id TEXT PRIMARY KEY,
                operation_id TEXT NOT NULL UNIQUE,
                payload TEXT NOT NULL
            )
        """)
        db.execute("""
            CREATE TABLE IF NOT EXISTS operaciones_confirmadas (
                operation_id TEXT PRIMARY KEY,
                recordatorio_id TEXT NOT NULL,
                metodo TEXT NOT NULL,
                payload TEXT NOT NULL
            )
        """)


def respuesta_recordatorio(fila):
    datos = json.loads(fila["payload"])
    return {"id": fila["id"], **datos}


class Api(BaseHTTPRequestHandler):

    def responder(self, codigo, datos):
        cuerpo = json.dumps(
            datos, ensure_ascii=False
        ).encode("utf-8")

        self.send_response(codigo)
        self.send_header("Content-Type", "application/json; charset=utf-8")
        self.send_header("Content-Length", str(len(cuerpo)))
        self.end_headers()
        self.wfile.write(cuerpo)

    def do_GET(self):
        ruta = urlsplit(self.path).path

        if ruta == "/health":
            return self.responder(200, {"estado": "ok"})

        if ruta == "/recordatorios":
            with conectar() as db:
                filas = db.execute(
                    "SELECT * FROM recordatorios ORDER BY rowid"
                ).fetchall()

            return self.responder(
                200, [respuesta_recordatorio(fila) for fila in filas]
            )

        if ruta.startswith("/operaciones/"):
            operation_id = unquote(
                ruta[len("/operaciones/"):]
            )

            if not operation_id or "/" in operation_id:
                return self.responder(400, {"error": "ID invalido"})

            with conectar() as db:
                fila = buscar_operacion(db, operation_id)

            if fila is None:
                return self.responder(
                    404, {"error": "Operacion no encontrada"}
                )

            return self.responder(
                200, respuesta_recordatorio(fila)
            )

        return self.responder(404, {"error": "Ruta no encontrada"})

    def do_POST(self):
        if urlsplit(self.path).path != "/recordatorios":
            return self.responder(404, {"error": "Ruta no encontrada"})

        self.guardar("POST")

    def do_PUT(self):
        prefijo = "/recordatorios/"
        ruta = urlsplit(self.path).path
        if not ruta.startswith(prefijo):
            return self.responder(404, {"error": "Ruta no encontrada"})

        recordatorio_id = unquote(ruta[len(prefijo):])
        if not recordatorio_id or "/" in recordatorio_id:
            return self.responder(400, {"error": "ID invalido"})

        self.guardar("PUT", recordatorio_id)

    def guardar(self, metodo, recordatorio_id=None):
        operation_id = self.headers.get("Idempotency-Key", "").strip()

        if not operation_id or len(operation_id) > 128:
            return self.responder(
                400, {"error": "Idempotency-Key requerido"}
            )

        try:
            longitud = int(self.headers.get("Content-Length", "0"))

            if not 0 < longitud <= 65536:
                return self.responder(
                    413, {"error": "Longitud no permitida"}
                )

            datos = json.loads(
                self.rfile.read(longitud).decode("utf-8")
            )

            if not isinstance(datos, dict):
                raise ValueError("Objeto JSON requerido")

            campos = (
                "titulo", "descripcion", "categoria",
                "prioridad", "estado"
            )

            if set(datos) != set(campos):
                raise ValueError("Campos de recordatorio incorrectos")

            if any(
                not isinstance(datos[campo], str)
                or not datos[campo].strip()
                for campo in ("titulo", "categoria", "prioridad", "estado")
            ):
                raise ValueError("Campos obligatorios invalidos")

            if datos["descripcion"] is not None and not isinstance(
                datos["descripcion"], str
            ):
                raise ValueError("Descripcion invalida")

        except (ValueError, UnicodeError, json.JSONDecodeError):
            return self.responder(
                400, {"error": "Solicitud JSON invalida"}
            )

        payload = json.dumps(
            datos, ensure_ascii=False, sort_keys=True
        )

        with conectar() as db:
            db.execute("BEGIN IMMEDIATE")

            estado, respuesta = guardar_operacion(
                db, metodo, recordatorio_id, operation_id, payload
            )

        return self.responder(estado, respuesta)


def buscar_operacion(db, operation_id):
    confirmada = db.execute(
        """
        SELECT recordatorio_id AS id, metodo, payload
        FROM operaciones_confirmadas WHERE operation_id = ?
        """,
        (operation_id,),
    ).fetchone()
    if confirmada is not None:
        return confirmada

    return db.execute(
        "SELECT id, 'POST' AS metodo, payload FROM recordatorios WHERE operation_id = ?",
        (operation_id,),
    ).fetchone()


def guardar_operacion(db, metodo, recordatorio_id, operation_id, payload):
    anterior = buscar_operacion(db, operation_id)
    if anterior is not None:
        if (
            anterior["metodo"] != metodo
            or anterior["payload"] != payload
            or (recordatorio_id is not None and anterior["id"] != recordatorio_id)
        ):
            return 409, {"error": "Clave usada con otros datos"}
        return 200, respuesta_recordatorio(anterior)

    guardar_recibo = """
        INSERT INTO operaciones_confirmadas
        (operation_id, recordatorio_id, metodo, payload) VALUES (?, ?, ?, ?)
    """
    if metodo == "PUT":
        actual = db.execute(
            "SELECT operation_id, payload FROM recordatorios WHERE id = ?",
            (recordatorio_id,),
        ).fetchone()
        if actual is None:
            return 404, {"error": "Recordatorio no encontrado"}

        # Preservar la respuesta de creaciones guardadas antes de incorporar recibos.
        if db.execute(
            "SELECT 1 FROM operaciones_confirmadas WHERE operation_id = ?",
            (actual["operation_id"],),
        ).fetchone() is None:
            db.execute(
                guardar_recibo,
                (actual["operation_id"], recordatorio_id, "POST", actual["payload"]),
            )
        db.execute(
            "UPDATE recordatorios SET payload = ? WHERE id = ?",
            (payload, recordatorio_id),
        )
    else:
        recordatorio_id = str(uuid.uuid4())
        db.execute(
            "INSERT INTO recordatorios(id, operation_id, payload) VALUES (?, ?, ?)",
            (recordatorio_id, operation_id, payload),
        )

    db.execute(guardar_recibo, (operation_id, recordatorio_id, metodo, payload))
    return (200 if metodo == "PUT" else 201), {"id": recordatorio_id, **json.loads(payload)}


if __name__ == "__main__":
    inicializar()
    servidor = ThreadingHTTPServer((HOST, PORT), Api)
    print(f"API disponible en http://{HOST}:{PORT}", flush=True)

    try:
        servidor.serve_forever()
    except KeyboardInterrupt:
        pass
    finally:
        servidor.server_close()