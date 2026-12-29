#!/bin/bash
# c.sh NAME "command..."  -> console command(s), one per arg
N=$1; shift; for c in "$@"; do echo "$c" > /tmp/srv/$N/in.fifo; done
