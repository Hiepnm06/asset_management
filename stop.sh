#!/bin/bash

APP_NAME="asset-management-gw"
APP_DIR="/home/ubuntu/gw-asset-management"
PID_FILE="$APP_DIR/app.pid"

if [ ! -f "$PID_FILE" ]; then
  echo "?? $APP_NAME is not running (no PID file)"
  exit 1
fi

PID=$(cat $PID_FILE)

if ! ps -p $PID > /dev/null 2>&1; then
  echo "?? Process not found, cleaning PID file"
  rm -f $PID_FILE
  exit 1
fi

echo "?? Stopping $APP_NAME (PID=$PID)..."

kill $PID

# ch? graceful shutdown
for i in {1..10}; do
  if ! ps -p $PID > /dev/null 2>&1; then
    echo "? Stopped"
    rm -f $PID_FILE
    exit 0
  fi
  sleep 1
done

echo "?? Force kill..."
kill -9 $PID
rm -f $PID_FILE
echo "?? Killed"