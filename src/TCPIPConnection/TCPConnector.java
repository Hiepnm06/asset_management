/*
 * To change this template, choose Tools | Templates
 * and open the template in the editor.
 */
package TCPIPConnection;

import DT.GW.Main;
import config.Config;
import config.RealTimeConfiguration;
import exceptions.RealtimeConfigurationException;
import java.io.IOException;
import java.net.ServerSocket;
import java.net.Socket;
import log.LogText2;

/**
 *
 * @author dac.nguyentat
 */
public class TCPConnector implements Runnable{
    public static final String CONFIG_FILENAME = "tcpconnection.cfg";
    public static final String STR_CONNECTION_LOG_FILENAME = "tcpconnection";
    
    public static final String TCP_SERVER_PORT ="TCP_LISTENING_PORT";
    public static final String TCP_SERVER_PING_COUNT ="PING_COUNT";
    public static final String TCP_SERVER_PING_INTERVAL ="PING_INTERVAL";
    
    public static LogText2 objConnectionLog;
    public static Main objMain;
        
    int iTCPPort;//TCP Port 
    ServerSocket serverSocket = null;//Server socket to listen on
    boolean bIsRunning = true;
    public static int PingCount;
    public static int PingInterval;
    
    public TCPConnector(Main objMain) throws Exception{
        this.objMain = objMain;
        
        objConnectionLog = new LogText2(STR_CONNECTION_LOG_FILENAME);
        objConnectionLog.setLogLevel(RealTimeConfiguration.getObjInt("iLogginLevel"));
        new Thread(objConnectionLog).start();
    }
    public void shutdown(){
        bIsRunning = false;
    }
    public void log(String sMsg){
        objConnectionLog.log(sMsg);
    }
    void log(String sMsg,int iLogLevel){
        objConnectionLog.log("AdminHanlder:"+ sMsg,iLogLevel);
    }
    
    public void loadConfig() throws Exception{
        Config objConfig = new Config();
        
        log("Loading configuration from file " + CONFIG_FILENAME + " ...");
        objConfig.init(CONFIG_FILENAME);

        //server port
        String sServerPort = objConfig.getProperty(TCP_SERVER_PORT);
        try{
            iTCPPort = Integer.parseInt(sServerPort);
            if(iTCPPort <=0){
                Main.reportError("Invalid TCP server port " + sServerPort);
            }
        }
        catch(NumberFormatException ex){
            Main.reportError("Invalid TCP server port " + sServerPort);
            throw new Exception("Invalid TCP server port");
        }
        log("TCP server port = " + iTCPPort);
        //times to try to send ping msg in case of ping failure
        String sPingCount = objConfig.getProperty(TCP_SERVER_PING_COUNT);
        if(sPingCount == null){
            PingCount = 3;
        }
        else{
            try{
                PingCount = Integer.parseInt(sPingCount);
            }
            catch(NumberFormatException exx){
                PingCount = 3;
            }
        }
        log("Retry ping count = " + PingCount);
        String sPingInterval = objConfig.getProperty(TCP_SERVER_PING_INTERVAL);
        if(sPingInterval == null){
            PingInterval = 60;//1 muinute
        }
        else{
            try{
                PingInterval = Integer.parseInt(sPingInterval);
            }
            catch(NumberFormatException exx){
                PingInterval = 60;
            }
        }
        log("Ping interval = " + PingInterval);
        objConfig.deinit();
    }
    
    void startListening() throws Exception{
        log("Opening TCP server port on " + iTCPPort + "...");
        serverSocket = new ServerSocket(iTCPPort);
        log("Successfully open TCP server on port: " + iTCPPort);
    }
    @Override
    public void run(){
        try{
            loadConfig();
        }
        catch(Exception ex){
            Main.reportError("Failed to start TCP Connector!");
            bIsRunning = false;
        }
        
        try{
            startListening();
        }
        catch(Exception ex){
            Main.reportError("Failed to start TCP Connector! Failed to listen to port " + iTCPPort + " Reason:" + ex.getMessage());
            bIsRunning = false;
        }
        //wait to accept connection request from client
        waitAndAcceptConnection();
        
        log("Thread quitted!");
    }
    
    void waitAndAcceptConnection(){
        Socket clientSocket = null;
        while(bIsRunning){
            String clientIPAddress = "";
            try {
                log("Waiting client request from clients...");
                clientSocket = serverSocket.accept();
                //get IP address of client connection and compared with server configuration
                clientIPAddress = clientSocket.getInetAddress().getHostAddress();
                log("Connect request from IP= " + clientIPAddress + " Validating IP...",LogText2.LOG_LEVEL_DEBUG);

                //check if that IP is in black list or not
                if(!validateIPAddress(clientIPAddress)) {
                    clientSocket.close();
                    clientSocket = null;
                    log("Connect request from " + clientIPAddress + " has been refused!",LogText2.LOG_LEVEL_DEBUG);
                    continue;
                }
                log("Connect request from " + clientIPAddress + " has been accepted",LogText2.LOG_LEVEL_DEBUG);
            } 
            catch (IOException e) {
                Main.reportError("Connection acception failed on port: " + iTCPPort + " Error:" + e.toString());
                bIsRunning = false;
            }
            if(bIsRunning){
                TCPConnectionHandler objNewConnection = TCPConnectionManager.createConnection(clientIPAddress,clientSocket);
                if(objNewConnection != null) new Thread(objNewConnection).start();
            }
        }//of while
    }
    boolean validateIPAddress(String IPAddress){
        try{
            String sEnabledIPs = RealTimeConfiguration.getString("sEnabledIPAddress");
            if(!sEnabledIPs.contains(IPAddress) && !validateIPAddressWithWildcard(sEnabledIPs,IPAddress)){
                Main.reportError("TCPConnector: refuse connection from " + IPAddress + ". Not enabled IP!");
                return false;
            }
            if(RealTimeConfiguration.getString("sBlockedIPAddress").contains(IPAddress)){
                Main.reportError("TCPConnector: refuse connection from " + IPAddress + ". Blocked IP!");
                return false;
            }
            return true;
        }
        catch(RealtimeConfigurationException ex){
            Main.reportError("TCPConnector: Critical error:" + ex);
            return false;
        }
    }
    boolean validateIPAddressWithWildcard(String sEnabledIPs,String IPAddress){
        //compare 255.255.255.*
        int iLastDotIndex = IPAddress.lastIndexOf(".");
        if(iLastDotIndex <=0) return false;
        String s255255255 = IPAddress.substring(0, iLastDotIndex);
        if(sEnabledIPs.contains(new StringBuffer(s255255255).append(".*").toString())){
            return true;
        }
        //compare 255.255.*.*
        iLastDotIndex = s255255255.lastIndexOf(".");
        if(iLastDotIndex <=0) return false;
        String s255255 = new StringBuffer(IPAddress.substring(0, iLastDotIndex)).append("*.*").toString();
        return sEnabledIPs.contains(s255255);
    }
}
