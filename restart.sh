#!/bin/bash

APP_NAME="asset-management-gw"
JAR_NAME="asset-management-gw-1.0.0.jar"
APP_DIR="/home/ubuntu/gw-asset-management"
PID_FILE="$APP_DIR/app.pid"

cd "$APP_DIR" || exit 1

echo "Restarting $APP_NAME..."

# Stop app if running
if [ -f "$PID_FILE" ]; then
  PID=$(cat "$PID_FILE")

  if ps -p "$PID" > /dev/null 2>&1; then
    echo "Stopping $APP_NAME (PID=$PID)..."
    kill "$PID"

    # wait graceful shutdown
    for i in {1..10}; do
      if ! ps -p "$PID" > /dev/null 2>&1; then
        echo "Stopped"
        rm -f "$PID_FILE"
        break
      fi
      sleep 1
    done

    if ps -p "$PID" > /dev/null 2>&1; then
      echo "Force kill $APP_NAME (PID=$PID)..."
      kill -9 "$PID"
      rm -f "$PID_FILE"
      echo "Killed"
    fi
  else
    echo "Process not found, cleaning stale PID file"
    rm -f "$PID_FILE"
  fi
else
  echo "$APP_NAME is not running (no PID file)"
fi

# Start app
echo "Starting $APP_NAME..."

nohup java -Xms512m -Xmx2048m -jar "$JAR_NAME" > /dev/null 2>&1 &

PID=$!
echo "$PID" > "$PID_FILE"

sleep 1

if ps -p "$PID" > /dev/null 2>&1; then
  echo "$APP_NAME restarted successfully (PID=$PID)"
  exit 0
else
  echo "Failed to restart $APP_NAME"
  rm -f "$PID_FILE"
  exit 1
fi
