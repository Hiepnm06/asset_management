/*
 * To change this license header, choose License Headers in Project Properties.
 * To change this template file, choose Tools | Templates
 * and open the template in the editor.
 */
package data;

import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;

/**
 *
 * @author Admin
 */
public class Ping extends BaseObject{
    String cmd;
    String data;
    public Ping(){
        cmd = Constants.COMMMAND_PING;
        data = "{" + "\"time\":\"" + Ping.getCurrentDateTime() + "\""+ "}";
    }
    public static String getCurrentDateTime(){
        DateTimeFormatter dtf = DateTimeFormatter.ofPattern("uuuu/MM/dd HH:mm:ss");
        ZonedDateTime now = ZonedDateTime.now();
        return dtf.format(now);
    }
    @Override
    public String toExchangeDataString(){
        StringBuilder objT = new StringBuilder();
        objT.append("{").append("\"cmd\":\"").append(cmd).append("\"");
        objT.append(",\"data\":").append(data).append("}");
        return objT.toString();
    }
}
