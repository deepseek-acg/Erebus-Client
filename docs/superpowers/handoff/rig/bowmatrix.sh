#!/bin/sh
# bowmatrix.sh OUT: the full pattern x distance matrix, 20 shots each
S=${S:-/tmp/erebus-rig}; : > $1
for P in still straight strafe hopstrafe stopgo; do for D in 15 25; do sh $S/rig/bowtest.sh $P 20 $D 2>/dev/null >> $1; done; done
echo done >> $1
