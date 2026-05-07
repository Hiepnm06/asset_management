/*
 * To change this license header, choose License Headers in Project Properties.
 * To change this template file, choose Tools | Templates
 * and open the template in the editor.
 */

package HTTPConnection;

import config.RealTimeConfiguration;
import exceptions.RealtimeConfigurationException;
import java.text.DateFormat;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.UUID;
import log.LogText2;
import org.vertx.java.core.Handler;
import org.vertx.java.core.http.HttpServer;
import org.vertx.java.core.http.HttpServerRequest;
import org.vertx.java.core.http.RouteMatcher;
import org.vertx.java.platform.Verticle;



/**
 *
 * @author thanhnc
 */
public class ChildVerticle extends Verticle {
    static final String LOG_FILE_NAME = "httpconnection";
    public static final String CONTENT_TYPE = "Content-Type";
    private final String uId;
    private int sum;
    LogText2 objLog;
    
    static String sHTTPEnableIPAddresses = "";
    static int iRequestTimedOut;
    
    public ChildVerticle(){        
        UUID idOne = UUID.randomUUID();
        this. uId = idOne.toString();
        try{
            objLog = new LogText2(LOG_FILE_NAME);
            objLog.setLogLevel(RealTimeConfiguration.getObjInt("iLogginLevel"));
                    
            sHTTPEnableIPAddresses = RealTimeConfiguration.getString("sHttpEnableIPs");
            if(sHTTPEnableIPAddresses == null){
                sHTTPEnableIPAddresses = "";
            }
            
            iRequestTimedOut = RealTimeConfiguration.getInt("iRequestTimedOut");
        }
        catch(Exception ex){
            
        }
    }    
    
    @Override
    public void start() {
        new Thread(objLog).start();
        HttpServer server = vertx.createHttpServer();
        // config server
        server.setAcceptBacklog(1000000);
        server.setTCPNoDelay(true);
        server.setSendBufferSize(16 * 1024);
        server.setReceiveBufferSize(16 * 1024);           
        
        // Create router
        RouteMatcher routeMatcher = new RouteMatcher();
        // register http
        registerHttpRequest(routeMatcher);
        
        try{
            server.requestHandler(routeMatcher).listen(RealTimeConfiguration.getInt("iHttpPort"),"0.0.0.0");
        }
        catch(RealtimeConfigurationException ex){
            
        }
    }
    private void registerHttpRequest(RouteMatcher routeMatcher){
        String sPath;
        try{
            sPath = RealTimeConfiguration.getString("sWebserviceName");
        }
        catch(RealtimeConfigurationException ex){
            sPath = "/webservices.dtnd";
        }
        routeMatcher.get("/", new Handler<HttpServerRequest>() {
            @Override
            public void handle(final HttpServerRequest req) {  
                DateFormat dateFormat = new SimpleDateFormat("yyyy/MM/dd HH:mm:ss");
                Date date = new Date();
                req.response().putHeader("Server", "DTND");   
                req.response().putHeader("Cookie", "JSESSIONID=1h7zfb80ugcib1grqq3ohv60cg;");
                req.response().end("Hello World " + uId + "(" + dateFormat.format(date) + ") sum " + sum++); 
            }
        });
        
        routeMatcher.noMatch(new Handler<HttpServerRequest>(){
            @Override
            public void handle(HttpServerRequest req) {
                req.response().end("<p>invalid url!</p>");
            }
        });
        
        routeMatcher.post(sPath, new Handler<HttpServerRequest>() {
            @Override
            public void handle(HttpServerRequest req) {
                // process request
                PostMsgHandler objHandler = new PostMsgHandler(objLog);
                objHandler.postProcessor(req);
            }
        });
    }
}
