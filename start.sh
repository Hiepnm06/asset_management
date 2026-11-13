#!/bin/bash

APP_NAME="asset-management-gw"
JAR_NAME="asset-management-gw-1.0.0.jar"
APP_DIR="/home/ubuntu/gw-asset-management"
PID_FILE="$APP_DIR/app.pid"

cd $APP_DIR || exit 1

if [ -f "$PID_FILE" ]; then
  PID=$(cat $PID_FILE)
  if ps -p $PID > /dev/null 2>&1; then
    echo "?? $APP_NAME is already running (PID=$PID)"
    exit 1
  else
    echo "?? Removing stale PID file"
    rm -f $PID_FILE
  fi
fi

echo "?? Starting $APP_NAME..."

nohup java -Xms512m -Xmx1024m -jar $JAR_NAME > /dev/null 2>&1 &

PID=$!
echo $PID > $PID_FILE

sleep 1

if ps -p $PID > /dev/null 2>&1; then
  echo "? $APP_NAME started (PID=$PID)"
else
  echo "? Failed to start $APP_NAME"
  rm -f $PID_FILE
fi