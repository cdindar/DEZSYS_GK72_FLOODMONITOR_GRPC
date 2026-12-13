"""Kommandozeilen-Client fuer den Flood Monitor (gRPC).

Beispiele:
  python flood_client.py stations --river Donau --active false
  python flood_client.py station ST-001
  python flood_client.py latest ST-001
  python flood_client.py measurements ST-001 --from 2026-12-06T10:00:00Z --limit 5 --level WARNING
  python flood_client.py alerts
  python flood_client.py subscribe ST-001 --timeout 30      (Abbruch mit Strg+C)
"""
import argparse
import asyncio
import sys

import grpc
from google.protobuf.timestamp_pb2 import Timestamp

import flood_monitor_pb2 as pb
import flood_monitor_pb2_grpc as pb_grpc

UNARY_TIMEOUT = 5  # Sekunden, Deadline fuer alle Unary-Aufrufe


# ---------- Anzeige ----------

def level_name(level):
    return pb.WarningLevel.Name(level).replace("WARNING_LEVEL_", "")


def status_name(status):
    return pb.StationStatus.Name(status).replace("STATION_STATUS_", "")


def print_station(s):
    print(f"{s.id}  {s.name} ({s.river})  aktiv={s.is_active}  {status_name(s.status)}  "
          f"Warnstufe={level_name(s.current_warning_level)}  "
          f"Grenzen {s.warning_water_level:.0f}/{s.critical_water_level:.0f} cm")


def print_measurement(m):
    print(f"{m.station_id}  {m.timestamp.ToJsonString()}  "
          f"Wasser {m.water_level} cm  Durchfluss {m.flow_rate} m3/s  Regen {m.rainfall} mm/h  "
          f"Akku {m.battery_level} %  {status_name(m.status)}  {level_name(m.warning_level)}")


# ---------- Hilfsfunktionen fuer Argumente ----------

def to_level(text):
    """NORMAL -> WARNING_LEVEL_NORMAL, None -> UNSPECIFIED (= kein Filter)."""
    if text is None:
        return pb.WARNING_LEVEL_UNSPECIFIED
    return pb.WarningLevel.Value("WARNING_LEVEL_" + text.upper())


def to_timestamp(text):
    ts = Timestamp()
    ts.FromJsonString(text)  # ISO-8601, z.B. 2026-12-06T10:00:00Z
    return ts


# ---------- Unary-Aufrufe (blockierender Stub) ----------

def run_unary(args, stub):
    if args.command == "stations":
        request = pb.ListStationsRequest(river=args.river or "", warning_level=to_level(args.level))
        if args.active is not None:  # optional-Feld nur setzen, wenn angegeben
            request.is_active = args.active == "true"
        for s in stub.ListStations(request, timeout=UNARY_TIMEOUT).stations:
            print_station(s)

    elif args.command == "station":
        print_station(stub.GetStation(pb.GetStationRequest(station_id=args.station_id), timeout=UNARY_TIMEOUT))

    elif args.command == "latest":
        request = pb.GetLatestMeasurementRequest(station_id=args.station_id)
        print_measurement(stub.GetLatestMeasurement(request, timeout=UNARY_TIMEOUT))

    elif args.command == "measurements":
        request = pb.ListMeasurementsRequest(station_id=args.station_id, limit=args.limit,
                                             warning_level=to_level(args.level))
        if args.from_time:
            request.from_time.CopyFrom(to_timestamp(args.from_time))
        if args.to_time:
            request.to_time.CopyFrom(to_timestamp(args.to_time))
        result = stub.ListMeasurements(request, timeout=UNARY_TIMEOUT).measurements
        if not result:
            print("Keine Messungen gefunden.")
        for m in result:
            print_measurement(m)

    elif args.command == "alerts":
        request = pb.ListAlertsRequest(river=args.river or "", warning_level=to_level(args.level))
        response = stub.ListAlerts(request, timeout=UNARY_TIMEOUT)
        if not response.alerts:
            print("Keine aktuellen Warnungen.")
        for m in response.alerts:
            print_measurement(m)
        print(f"davon CRITICAL: {response.critical_count}")


# ---------- Live-Abo (asynchroner Stub) ----------

async def subscribe(args):
    async with grpc.aio.insecure_channel(args.server) as channel:
        stub = pb_grpc.FloodMonitorServiceStub(channel)
        request = pb.SubscribeMeasurementsRequest(station_id=args.station_id, warning_level=to_level(args.level))
        call = stub.SubscribeMeasurements(request, timeout=args.timeout)  # timeout=None -> ohne Deadline
        print(f"Abo fuer {args.station_id} gestartet (Strg+C beendet das Abo) ...")
        try:
            async for m in call:
                print_measurement(m)
        finally:
            call.cancel()  # Abo beim Server abmelden (z.B. nach Strg+C)


# ---------- Programmstart ----------

def parse_args():
    parser = argparse.ArgumentParser(description="Flood Monitor gRPC-Client")
    parser.add_argument("--server", default="localhost:9090", help="Adresse des gRPC-Servers")
    sub = parser.add_subparsers(dest="command", required=True)

    p = sub.add_parser("stations", help="Stationen auflisten")
    p.add_argument("--river")
    p.add_argument("--active", choices=["true", "false"])
    p.add_argument("--level", choices=["NORMAL", "WARNING", "CRITICAL", "UNKNOWN"])

    sub.add_parser("station", help="eine Station anzeigen").add_argument("station_id")
    sub.add_parser("latest", help="neueste Messung anzeigen").add_argument("station_id")

    p = sub.add_parser("measurements", help="historische Messungen")
    p.add_argument("station_id")
    p.add_argument("--from", dest="from_time", help="z.B. 2026-12-06T10:00:00Z")
    p.add_argument("--to", dest="to_time")
    p.add_argument("--limit", type=int, default=0, help="1-1000, Standard 100")
    p.add_argument("--level", choices=["NORMAL", "WARNING", "CRITICAL", "UNKNOWN"])

    p = sub.add_parser("alerts", help="aktuelle Warnungen")
    p.add_argument("--river")
    p.add_argument("--level", choices=["WARNING", "CRITICAL"])

    p = sub.add_parser("subscribe", help="Live-Messungen abonnieren")
    p.add_argument("station_id")
    p.add_argument("--level", choices=["NORMAL", "WARNING", "CRITICAL"])
    p.add_argument("--timeout", type=float, help="Deadline in Sekunden (Standard: ohne, Abbruch mit Strg+C)")
    return parser.parse_args()


def main():
    args = parse_args()
    try:
        if args.command == "subscribe":
            asyncio.run(subscribe(args))
        else:
            # ein Channel fuer alle Unary-Aufrufe, wird am Ende geschlossen
            with grpc.insecure_channel(args.server) as channel:
                run_unary(args, pb_grpc.FloodMonitorServiceStub(channel))
    except grpc.RpcError as e:
        if e.code() == grpc.StatusCode.UNAVAILABLE:
            print(f"Fehler: Server {args.server} ist nicht erreichbar.")
        elif e.code() == grpc.StatusCode.DEADLINE_EXCEEDED:
            print("Zeit abgelaufen (Deadline). Abo bzw. Anfrage beendet.")
        else:
            print(f"Fehler {e.code().name}: {e.details()}")
        sys.exit(1)
    except ValueError as e:  # z.B. falsches Datumsformat
        print(f"Ungueltige Eingabe: {e}")
        sys.exit(1)
    except KeyboardInterrupt:
        print("Abo beendet.")


if __name__ == "__main__":
    main()
