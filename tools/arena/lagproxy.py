#!/usr/bin/env python3
"""lagproxy.py LISTEN_PORT TARGET_PORT ONE_WAY_MS JITTER_MS [smooth]: TCP proxy between two ports of this machine that
delays each chunk by ONE_WAY_MS +- JITTER_MS (uniform) in each direction, keeping order (TCP)."""
import asyncio, random, sys, time

PORT, TARGET = int(sys.argv[1]), int(sys.argv[2])
DELAY, JIT = float(sys.argv[3]) / 1000, float(sys.argv[4]) / 1000
# "smooth": the jitter drifts (a random walk, stepped at most every 20 ms) instead of being drawn per chunk, so packets
# sent a few ms apart arrive a few ms apart, as on a real link; per chunk, two packets 1 ms apart could land 60 apart
SMOOTH = len(sys.argv) > 5 and sys.argv[5] == "smooth"


async def pipe(reader, writer):
    q = asyncio.Queue()
    last = [0.0]
    off = [0.0, 0.0]  # current jitter, time it was last stepped

    async def pump():
        while True:
            due, data = await q.get()
            if data is None:
                writer.close()
                return
            wait = due - time.monotonic()
            if wait > 0:
                await asyncio.sleep(wait)
            writer.write(data)
            await writer.drain()

    task = asyncio.create_task(pump())
    try:
        while True:
            data = await reader.read(65536)
            now = time.monotonic()
            if SMOOTH:
                if now - off[1] > 0.02:
                    off[0] = max(-JIT, min(JIT, off[0] + random.uniform(-JIT / 3, JIT / 3)))
                    off[1] = now
                j = off[0]
            else:
                j = random.uniform(-JIT, JIT)
            due = max(last[0], now + DELAY + j)
            last[0] = due
            if not data:
                await q.put((due, None))
                break
            await q.put((due, data))
    except Exception:
        await q.put((0, None))
    await task


async def handle(cr, cw):
    sr, sw = await asyncio.open_connection('127.0.0.1', TARGET)
    await asyncio.gather(pipe(cr, sw), pipe(sr, cw), return_exceptions=True)


async def main():
    srv = await asyncio.start_server(handle, '127.0.0.1', PORT)
    async with srv:
        await srv.serve_forever()

asyncio.run(main())
