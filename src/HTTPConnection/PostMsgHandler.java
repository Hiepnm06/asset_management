/*
 * To change this license header, choose License Headers in Project Properties.
 * To change this template file, choose Tools | Templates
 * and open the template in the editor.
 */

package HTTPConnection; 

import static HTTPConnection.ChildVerticle.iRequestTimedOut;
import Utils.MsgQueue.CommunicationData;
import Utils.MsgQueue.DataQueue;
import DT.GW.Main;
import data.BaseObject;
import data.Response;
import log.LogText2;
import org.json.JSONObject;
import org.vertx.java.core.Handler;
import org.vertx.java.core.buffer.Buffer;
import org.vertx.java.core.http.HttpServerRequest;

/**
 *
 * @author thanhnc
 */
public class PostMsgHandler {
    static final String RESPONSE_HEADER = "DTND";
    LogText2 objLog;
    
    private final String contentType = "application/json; charset=UTF-8";
    
    public PostMsgHandler(LogText2 objLog){
        this.objLog = objLog;
    }
    public String getContentType(){
        return this.contentType;
    }
    void log(String sMsg){
        objLog.log(sMsg);
    }
    void log(String sMsg,int iLogLevel){
        objLog.log(sMsg, iLogLevel);
    }
    public void postProcessor(final HttpServerRequest req){        
        req.bodyHandler(new Handler<Buffer>(){         
            @Override
            public void handle(Buffer buff){ 
                String sContent = "";
                String sResult = "";
                long l1 = System.currentTimeMillis();
                Response objResponse;
                
                try{
                    sContent = buff.toString();
                    //check if request from valid IP
                    String sRequestIP = req.remoteAddress().getAddress().getHostAddress();
                    int iIPIndex = ChildVerticle.sHTTPEnableIPAddresses.indexOf(sRequestIP);
                    if((iIPIndex <0) && !HttpConnector.validateIPAddressWithWildcard(ChildVerticle.sHTTPEnableIPAddresses, sRequestIP)){
                        log("Illegal access from IP " + sRequestIP + " Msg:" + sContent +  sContent,LogText2.LOG_LEVEL_ERROR);
                        return;
                    }
                    log(sRequestIP + "->:" + sContent,LogText2.LOG_LEVEL_DEBUG);
                    
                    DataQueue objReponseQueue = new DataQueue();
                        
                    objReponseQueue.setTimeOut(iRequestTimedOut);
                    
                    BaseObject objT = objReponseQueue.getNoWait();
                    if(objT == null){
                        objResponse = new Response(-1, "TimedOut", "[]");
                    }
                    else{
                        objResponse = (Response)objT;
                    }
                }//of try                    
                catch(Exception ex){
                    objResponse = new Response(-9999, "Unexpected error", "[]");
                    Main.reportError("HTTP process " + sContent + " Error:" + ex.toString());
                }                           
                JSONObject json = new JSONObject();
                
                json.put("rc", objResponse.rc);
                json.put("rs", objResponse.rs);
                json.put("data", objResponse.data);
                
                sResult = json.toString();
                        
                long l2 = System.currentTimeMillis();
                objLog.log("Process " + sContent + " in " + (l2-l1) + " ms!");
                
                req.response().setChunked(true);
                req.response().putHeader("Server", RESPONSE_HEADER);
                req.response().putHeader("Content-Type", contentType);
                req.response().end(sResult);
            }    
        });                      
    }
}