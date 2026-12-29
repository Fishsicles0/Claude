#!/bin/bash
for N in "$@"; do kill $(cat /tmp/inst/$N/pid) $(cat /tmp/inst/$N/xpid) 2>/dev/null; done; true
