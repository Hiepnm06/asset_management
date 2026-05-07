/*
 * To change this license header, choose License Headers in Project Properties.
 * To change this template file, choose Tools | Templates
 * and open the template in the editor.
 */
package DT.GW;

import BO.BOConnectionManager;
import TCPIPConnection.TCPConnector;
import Utils.MsgQueue.CommunicationDataQueue;
import Utils.MsgQueue.DataQueue;
import config.RealTimeConfiguration;
import data.GenericData;
import data.Response;
import exceptions.RealtimeConfigurationException;
import java.net.URL;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import log.ErrorLog;
import log.LogText2;
import org.json.JSONObject;
import org.vertx.java.core.AsyncResult;
import org.vertx.java.core.AsyncResultHandler;
import org.vertx.java.core.json.JsonObject;

/**
 *
 * @author Admin
 */
public class Main {
    
    LogText2 objMainLog;
    static CommunicationDataQueue objBOQueue;
    static DataQueue objProcessingEventBOQueue;
    static CommunicationDataQueue objSynchronizingBOQueue;
    static CommunicationDataQueue objMarketDataBOQueue;
    BOConnectionManager objBOManager;
    boolean bIsRunning;
    
    TCPConnector objTCPConnector;
    
    /**
     * @param args the command line arguments
     */
    public static void main(String[] args) {
        
//        try{
//            SecuredConfig.encryptConfig("E:\\NetBeansProjects\\API.GW\\bo.cfg");
//        }
//        catch(Exception ex){
//            System.out.println("Error:" + ex.toString());
//        }

        
        
        Main objMain = new Main();
        
        try{
            objMain.initialize();
        }
        catch(Exception ex){
            ErrorLog.log("Initialization failed! Error=" + ex.toString());
            ErrorLog.log("Application quits!");
            System.exit(-1);
        }
        try{
            objMain.start();
        }
        catch(Exception ex){
            ErrorLog.log("Starting failed! Error=" + ex.toString());
            ErrorLog.log("Application quits!");
            System.exit(-1);
        }
        //hook
        ShutdownHook  customShutdownHook = new ShutdownHook(objMain);
        Runtime.getRuntime().addShutdownHook(customShutdownHook);
    }
    public void initialize() throws Exception{
        //starting the static error logging
        ErrorLog.start("error");
        //initialize realtime configuration
        RealTimeConfiguration.loadConfig("realtime_config.cfg");
        
        //main log
        objMainLog = new LogText2("main");
        //set the log level to realtime configuration so that we can change the 
        //log level realtime
        objMainLog.setLogLevel(RealTimeConfiguration.getObjInt("iLogginLevel"));
        new Thread(objMainLog).start();
        
        //initialize global variables
        initializeGlobalVariables();
        bIsRunning = true;
    }
    void initializeGlobalVariables(){
        objBOQueue = new CommunicationDataQueue();
        objProcessingEventBOQueue = new DataQueue();
        objSynchronizingBOQueue = new CommunicationDataQueue();
        objMarketDataBOQueue = new CommunicationDataQueue();
    }
    
    public static CommunicationDataQueue getBOQueue(){
        return objBOQueue;
    }
    public static CommunicationDataQueue getSynchronizeBOQueue(){
        return objSynchronizingBOQueue;
    }
    public static CommunicationDataQueue getMarketDataBOQueue(){
        return objMarketDataBOQueue;
    }
    public static DataQueue getEventProcessQueue(){
        return objProcessingEventBOQueue;
    }
    
    public boolean isRunning(){
        return bIsRunning;
    }
    public void shutdown(){
        bIsRunning=false;
    }
    public void log(String sMsg){
        objMainLog.log(sMsg);
    }
    public static void reportError(String sMsg){
        ErrorLog.log(sMsg);
    }
    public void start() throws Exception{
        log("Starting...");
        
        //start TCP connector
        startTCPConnector();
        
        //startHttpConnector
        startHttpConnector();
        
        //start BO query
        startBOManager();
                
        log("Started!");
    }
    public void startHttpConnector() {        
        // start vert webserver
        int procs = Runtime.getRuntime().availableProcessors();
        int iNumberOfDeployedVerticle = 8;
        
        try{
            iNumberOfDeployedVerticle= RealTimeConfiguration.getInt("iNumberOfDeployedVerticle");
        }
        catch(RealtimeConfigurationException ex){
            
        }
        int instances = Math.min(iNumberOfDeployedVerticle, procs);
        
        log("Starting HttpConnector...");
        
        JsonObject config = new JsonObject();
        
        try {
            URL[] classpath = {};
            HTTPConnection.HttpConnector.pfm.deployVerticle("HTTPConnection.ChildVerticle", config, classpath,instances, null,
                new AsyncResultHandler<String>() {            
                    @Override
                    public void handle(AsyncResult<String> e) {
                        if (e.succeeded()){
                            log("HttpConnector started!");
                        }
                        else{
                            reportError(new StringBuffer("Failed to start HttpConnector. Error=").append(e.toString()).toString());
                        }                    
                    }                
                }
            );	            
            
        } 
        catch (Exception ex) {
            reportError(new StringBuffer("Failed to start HttpConnector. Error=").append(ex.toString()).toString());
        }
    }
    public void startBOManager() throws Exception{
        objBOManager = new BOConnectionManager(this);
        new Thread(objBOManager).start();
        
    }
    public void startTCPConnector() throws Exception{
        objTCPConnector = new TCPConnector(this);
        new Thread(objTCPConnector).start();
    }
    
    public void test(){
        Response oR = new Response(1, null, "[{\"C_PRODUCT_CODE\":\"UPW_122025\",\"C_PRODUCT_NAME\":\"Sản phẩm UPWEALTH-122025\",\"C_EFFECT_DATE\":\"02/12/2025\",\"C_EXPIRE_DATE\":\"31/01/2026\",\"C_COMM_RATE\":0.15,\"C_CALL_RATE\":0.49,\"C_FORCE_RATE\":0.4,\"C_AFTER_CALL_RATE\":0.5,\"C_LOAN_LIMIT\":2.0E9,\"C_IM_RATE\":0.3,\"C_RECEIVE_DAY_NUMBER\":1.0,\"C_RECEIVE_TYPE\":\"3\",\"C_FEE_PAYLATE\":0.0,\"C_FEE_PAY_INDAY\":0.0,\"C_FEE_SUPPORT\":0.0,\"C_FEE_EXTEND\":0.5,\"C_FEE_SERVICE\":0.0,\"C_TERM\":10.0,\"C_LOAN_USED\":0.0,\"C_INTEREST_RATE\":12.5,\"C_EXPIRE_RATE\":18.75,\"C_EXTEND_RATE\":12.5,\"C_LOAN_LIMIT\":2.0E9,\"C_LOAN_CUST\":2.0E8,\"C_LOAN_PENDING\":2.0E9,\"C_BANK_CODE\":\"6677771\"}]");
        JSONObject json = new JSONObject();
                
        json.put("rc", oR.rc);
        json.put("rs", oR.rs);
        json.put("data", oR.data);
                
        String sResult = json.toString();
        
        System.out.println(sResult);
        
        String sData = "{\"cmd\":\"LAST_PRICE\",\"data\":{\"symbol\":\"VN30F2307\",\"lastPrice\":\"1139.10\"}}";
        
        try{
            JsonObject objJSON = new JsonObject(sData);
            String sMsgType = objJSON.getString("cmd");
            
            GenericData objReceivedData = GenericData.parse(sData);
        }
        catch(Exception ex){
            System.out.println("1");
        }
        
        LocalDate initialDate = LocalDate.now();
        LocalDate finalDate = LocalDate.parse("2023-07-03");
        long lDays = ChronoUnit.DAYS.between(initialDate, finalDate);
        System.out.println("Days between=" + lDays);
        
        finalDate = LocalDate.parse("2023-06-30");
        lDays = ChronoUnit.DAYS.between(initialDate, finalDate);
        System.out.println("Days between=" + lDays);
        
        finalDate = LocalDate.parse("2023-06-29");
        lDays = ChronoUnit.DAYS.between(initialDate, finalDate);
        System.out.println("Days between=" + lDays);
        
        String sMsg = "{\"id\":1191,\"type\":\"async\",\"originalID\":\"\",\"cmd\":\"tp\",\"data\":{\"msgid\":\"12345\",\"type\":\"TopPrice\",\"sym\":\"VN30F2307\",\"side\":\"B\",\"bbp1\":1,\"bbv1\":1,\"bbp2\":2,\"bbv2\":2,\"bbp3\":3,\"bbv3\":3,\"bbp4\":4,\"bbv4\":4,\"bbp5\":5,\"bbv5\":5,\"bbp6\":6,\"bbv6\":6,\"bbp7\":7,\"bbv7\":7,\"bbp8\":8,\"bbv8\":8,\"bbp9\":9,\"bbv9\":9,\"bbp10\":10,\"bbv10\":10}}";
        GenericData objReceivedData = GenericData.parse(sMsg);
        System.out.println(objReceivedData.cmd);
        System.out.println(objReceivedData.data);
        System.out.println("1");
    }
}
/*
*Function
*	Custom hook for shutting down the application (cleaning memory, closing server socket, etc...)
*/
class ShutdownHook extends Thread {
    Main objMain;
    public ShutdownHook(Main objMain){
        this.objMain = objMain;
    }
    @Override
    public void run() {
        objMain.shutdown();
    }
}
