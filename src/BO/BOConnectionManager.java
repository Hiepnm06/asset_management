/*
 * To change this license header, choose License Headers in Project Properties.
 * To change this template file, choose Tools | Templates
 * and open the template in the editor.
 */

package BO;

import DT.GW.Main;
import config.Config;
import config.RealTimeConfiguration;
import log.LogText2;

/**
 *
 * @author dacnt
 */
public class BOConnectionManager implements Runnable{
    static final String LOG_FILENAME = "bo";
    static final String CONFIG_FILENAME = "bo.cfg";
    
    static final String PROPERTY_URL = "DBURL";
    static final String PROPERTY_USERNAME = "DBUSERNAME";
    static final String PROPERTY_PASSWORD = "DBPASSWORD";
    static final String PROPERTY_NO_OF_PROCESSOR = "NO_OF_PROCESSOR";    
    
    static final int DEFAULT_NO_OF_PROCESSOR = 4;
    
    Main objMain;
    boolean bIsRunning;
    LogText2 objLog;
    
    int iNumberOfProcessor;
    String sURL;
    String sUserName;
    String sPassword;
    
    BOHandler[] arBOHandler;
        
    public BOConnectionManager(Main objMain){
        this.objMain = objMain;
        try{
            objLog= new LogText2(LOG_FILENAME);
            objLog.setLogLevel(RealTimeConfiguration.getObjInt("iLogginLevel"));
            new Thread(objLog).start();
        }
        catch(Exception ex){
            
        }
        bIsRunning= true;
    }
    public void log(String sMsg){
        objLog.log(new StringBuffer("[BOConnectionManager]:").append(sMsg).toString());
    }
    public void log(String sMsg,int iLogLevel){
        objLog.log(new StringBuffer("[BOConnectionManager]:").append(sMsg).toString(),iLogLevel);
    }
    public void shutdown(){
        bIsRunning = false;
        if(arBOHandler != null){
            for(int i=0;i<iNumberOfProcessor;i++){
                if(arBOHandler[i] != null){
                    arBOHandler[i].shutdown();
                }
            }
        }
    }
    void loadConfig() throws Exception{
        Config objConfig = new Config();
        objConfig.init(CONFIG_FILENAME);
        sURL = objConfig.getProperty(PROPERTY_URL);
        sUserName = objConfig.getProperty(PROPERTY_USERNAME);
        sPassword = objConfig.getProperty(PROPERTY_PASSWORD);
        String sNumberOfProcessor = objConfig.getProperty(PROPERTY_NO_OF_PROCESSOR);
        if(sNumberOfProcessor != null && sNumberOfProcessor.length() > 0){
            try{
                iNumberOfProcessor = Integer.parseInt(sNumberOfProcessor);
                if(iNumberOfProcessor <=0 || iNumberOfProcessor > 16){
                    iNumberOfProcessor = DEFAULT_NO_OF_PROCESSOR;
                }
            }
            catch(NumberFormatException ex){
                iNumberOfProcessor = DEFAULT_NO_OF_PROCESSOR;
            }
        }
        else{
            iNumberOfProcessor = DEFAULT_NO_OF_PROCESSOR;
        }
        
        if(sURL.length() == 0 || sUserName.length() == 0 || sPassword.length() == 0){
            throw new Exception("Invalid BO configuration ");
        }
        objConfig.deinit();
    }
    @Override
    public void run(){
        log("BOConnectionManager is starting...");
        //load config
        try{
            loadConfig();
            log("BOConnectionManager configuration is loaded...");
        }
        catch(Exception ex){
            Main.reportError("BOConnectionManager: Error=" + ex.toString());
            bIsRunning= false;
        }
        if(bIsRunning){
            arBOHandler = new BOHandler[iNumberOfProcessor];
            log("BOConnectionManager starting handler " + (1));
            arBOHandler[0] = new BOHandler(objMain,
                                           objLog,
                                           0,
                                           sURL, 
                                           sUserName,
                                           sPassword,
                                           Main.getBOQueue(),
                                           1);
            new Thread(arBOHandler[0]).start();
            
            while(!arBOHandler[0].isDBConnected()){
                log("BOConnectionManager is waiting for handler 1 to connect to DB...");
                try{
                    Thread.sleep(1000);
                }
                catch(Exception exx){
                    
                }
            }
            log("BOConnectionManager: handler 1 has been connected to DB. Continue!");
            
            for(int i=1;i<iNumberOfProcessor;i++){
                log("BOConnectionManager starting handler " + (i+1));
                arBOHandler[i] = new BOHandler(objMain,
                                               objLog,
                                               i,
                                               sURL, 
                                               sUserName,
                                               sPassword,
                                               Main.getBOQueue(),
                                               (i+1));
                new Thread(arBOHandler[i]).start();
            }
            log("BOConnectionManager is started!");
        }
    }
}
