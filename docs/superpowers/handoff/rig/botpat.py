"""botpat.py PATTERN SECS: drive the bot client (:98) with a movement pattern for SECS seconds, then release keys.
still | straight (A) | bridge (shift+S held, right click every 3 ticks: backward sneak-bridging) | strafe (A/D, 4-12 ticks each) | hopstrafe (strafe + space held) | stopgo (A 10-20, none 5-15)"""
import ctypes, sys, time, random
x = ctypes.CDLL("libX11.so.6"); t = ctypes.CDLL("libXtst.so.6")
x.XOpenDisplay.restype = ctypes.c_void_p
x.XStringToKeysym.restype = ctypes.c_ulong
x.XKeysymToKeycode.argtypes = [ctypes.c_void_p, ctypes.c_ulong]
t.XTestFakeKeyEvent.argtypes = [ctypes.c_void_p, ctypes.c_uint, ctypes.c_int, ctypes.c_ulong]
x.XFlush.argtypes = [ctypes.c_void_p]
t.XTestFakeButtonEvent.argtypes = [ctypes.c_void_p, ctypes.c_uint, ctypes.c_int, ctypes.c_ulong]
d = x.XOpenDisplay(b":98")
def key(n, down):
    t.XTestFakeKeyEvent(d, x.XKeysymToKeycode(d, x.XStringToKeysym(n.encode())), down, 0); x.XFlush(d)
p, secs = sys.argv[1], float(sys.argv[2]); end = time.time() + secs
tick = lambda lo, hi: random.randint(lo, hi) * 0.05
try:
    if p == "bridge":
        key("Shift_L", 1); key("s", 1)
        while time.time() < end:
            t.XTestFakeButtonEvent(d, 3, 1, 0); x.XFlush(d); time.sleep(0.03)
            t.XTestFakeButtonEvent(d, 3, 0, 0); x.XFlush(d); time.sleep(0.12)
    elif p == "straight":
        key("a", 1); time.sleep(secs)
    elif p in ("strafe", "hopstrafe"):
        if p == "hopstrafe": key("space", 1)
        k = random.choice("ad")
        while time.time() < end:
            key(k, 1); time.sleep(tick(4, 12)); key(k, 0); k = "d" if k == "a" else "a"
    elif p == "stopgo":
        while time.time() < end:
            key("a", 1); time.sleep(tick(10, 20)); key("a", 0); time.sleep(tick(5, 15))
    else:
        time.sleep(secs)
finally:
    for k in ("a", "d", "space", "w", "s", "Shift_L"): key(k, 0)
