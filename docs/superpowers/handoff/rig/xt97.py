"""Tiny XTest driver: xt.py move X Y | click B | down B | up B | key NAME | keydown NAME | keyup NAME | scroll N | drag X1 Y1 X2 Y2"""
import ctypes, sys, time
x = ctypes.CDLL("libX11.so.6"); t = ctypes.CDLL("libXtst.so.6")
x.XOpenDisplay.restype = ctypes.c_void_p
x.XStringToKeysym.restype = ctypes.c_ulong
x.XKeysymToKeycode.argtypes = [ctypes.c_void_p, ctypes.c_ulong]
t.XTestFakeMotionEvent.argtypes = [ctypes.c_void_p, ctypes.c_int, ctypes.c_int, ctypes.c_int, ctypes.c_ulong]
t.XTestFakeButtonEvent.argtypes = [ctypes.c_void_p, ctypes.c_uint, ctypes.c_int, ctypes.c_ulong]
t.XTestFakeKeyEvent.argtypes = [ctypes.c_void_p, ctypes.c_uint, ctypes.c_int, ctypes.c_ulong]
x.XFlush.argtypes = [ctypes.c_void_p]
d = x.XOpenDisplay(b":97")
def flush(): x.XFlush(d)
def move(a, b): t.XTestFakeMotionEvent(d, -1, int(a), int(b), 0); flush()
def rel(a, b): t.XTestFakeRelativeMotionEvent(d, int(a), int(b), 0); flush()
def btn(b, down): t.XTestFakeButtonEvent(d, int(b), down, 0); flush()
def key(name, down): kc = x.XKeysymToKeycode(d, x.XStringToKeysym(name.encode())); t.XTestFakeKeyEvent(d, kc, down, 0); flush()
a = sys.argv[1:]
while a:
    c = a.pop(0)
    if c == "move": move(a.pop(0), a.pop(0))
    elif c == "click": b = a.pop(0); btn(b, 1); time.sleep(0.05); btn(b, 0)
    elif c == "down": btn(a.pop(0), 1)
    elif c == "up": btn(a.pop(0), 0)
    elif c == "key": n = a.pop(0); key(n, 1); time.sleep(0.05); key(n, 0)
    elif c == "keydown": key(a.pop(0), 1)
    elif c == "keyup": key(a.pop(0), 0)
    elif c == "scroll":
        n = int(a.pop(0)); b = 4 if n > 0 else 5
        for _ in range(abs(n)): btn(b, 1); btn(b, 0); time.sleep(0.05)
    elif c == "drag":
        x1, y1, x2, y2 = (int(a.pop(0)) for _ in range(4))
        move(x1, y1); time.sleep(0.1); btn(1, 1); time.sleep(0.1)
        for i in range(1, 21): move(x1 + (x2 - x1) * i / 20, y1 + (y2 - y1) * i / 20); time.sleep(0.03)
        time.sleep(0.1); btn(1, 0)
    elif c == "sleep": time.sleep(float(a.pop(0)))
    elif c == "rel": rel(a.pop(0), a.pop(0))
    elif c == "wiggle":  # wiggle SECS AMP: a hand on the mouse, small relative moves that wander and come back
        import random
        end = time.time() + float(a.pop(0)); amp = int(a.pop(0)); cx = cy = 0
        while time.time() < end:
            dx = random.randint(-amp, amp) - cx // 20; dy = random.randint(-amp, amp) // 2 - cy // 10
            cx += dx; cy += dy; rel(dx, dy); time.sleep(0.008)
    time.sleep(0.05)
