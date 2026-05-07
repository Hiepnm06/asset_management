ps -ef | grep java | grep API.GW.jar |  awk '{print "kill -9 ", $2}' > 1.sh
chmod 755 1.sh
./1.sh

rm -rf 1.sh *.txt

sleep 2

nohup java -Dlog4j2.configurationFile=config/log4j2.yml -Dfile.encoding=UTF-8 -Xmx2048m -Xms512m -jar API.GW.jar > $(date '+%Y%m%d').txt &