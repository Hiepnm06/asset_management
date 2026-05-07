/*
 * To change this template, choose Tools | Templates
 * and open the template in the editor.
 */
package TCPIPConnection; 

import Utils.MsgQueue.CommunicationData;
import Utils.MsgQueue.DataQueue;
import DT.GW.Main;
import data.BaseObject;
import data.Constants;
import data.GenericData;
import data.Ping;
import java.net.Socket;
import log.LogText;
import log.LogText2;
import net.ClientSocketBase;
import org.vertx.java.core.json.JsonObject;

/**
 *
 * @author dac.nguyentat
 */
public class TCPConnectionHandler extends ClientSocketBase implements Runnable {
    public static final  int MAX_TCP_DATA_LENGTH = 65536; 
    LogText2 objConnectionLog;
    boolean bIsRunning = true;
    
    public DataQueue objDataQueue;
    Main objMain;
    private final String ConnectionID;
    long lLastMsgTimeInMilis;
    
    int PingCount;
    int iCurrentPingCount;
    long lPingIntervalInMilis;
    Ping objPing;
    SendDataToClient objSendDataToClientThread;
    
    public TCPConnectionHandler(Main objMain,
                                Socket clientSocket, 
                                LogText2 objLog, 
                                int iPingCount,
                                int iPingIntervalInSeconds,
                                String sID) throws Exception{
        super(clientSocket,1);
        this.objMain = objMain;
        this.ConnectionID = sID;
        this.objConnectionLog = objLog;
        this.PingCount = iPingCount + 1;
        this.lPingIntervalInMilis = iPingIntervalInSeconds * 1000;
        this.iCurrentPingCount = 0;
        this.objPing = new Ping();
        //set keep alive
        this.clientSocket.setKeepAlive(true);
        //no delay on
        this.clientSocket.setTcpNoDelay(true);
        //set no timed out
        this.clientSocket.setSoTimeout(0);

        objDataQueue = new DataQueue();
        
        lLastMsgTimeInMilis = 0;
        bIsRunning = true;
        objSendDataToClientThread = new SendDataToClient();
    }
    
    public void log(String sMsg){
        objConnectionLog.log(ConnectionID + ":" + sMsg);
    }
    public void log(String sMsg,int iLogLevel){
        objConnectionLog.log(ConnectionID + ":" + sMsg,iLogLevel);
    }
    public void shutdown(){
        bIsRunning = false;
        closeConnection();
        TCPConnectionManager.closeConnection(this);
        Main.reportError("Connection " + ConnectionID + " is down!");
    }
    @Override
    public void run(){
        log("Connection " + ConnectionID + " started!",LogText2.LOG_LEVEL_DEBUG);
        new Thread(objSendDataToClientThread).start();
        try{
            while(bIsRunning){
                String sMsg = receiveMessage();
                if(sMsg != null){
                    log("Receive:" + sMsg,LogText.LOG_LEVEL_DEBUG);
                    lLastMsgTimeInMilis = System.currentTimeMillis();
                    iCurrentPingCount = 0;
                    log(new StringBuffer("Connection ").append(ConnectionID).append(" received:").append(sMsg).toString(),LogText.LOG_LEVEL_DEBUG);
                    
                    //parse msg type
                    String sMsgType = getMsgType(sMsg);
                    
                    if(sMsgType == null){
                        //something wrong!
                    }
                    else{
                        if(!sMsgType.equals(Constants.COMMMAND_HEARTBEAT)){
                            GenericData objReceivedData = GenericData.parse(sMsg);
                            //process message here
                            processMsg(objReceivedData);
                        }
                    }
                }
            }
        }
        catch(Exception ex){
            closeConnection();
            bIsRunning = false;
        }
        //report to ConnectionManager
        TCPConnectionManager.closeConnection(this);
        log("Connection " + ConnectionID + " quitted!",LogText2.LOG_LEVEL_DEBUG);
    }
    String getMsgType(String sMsg) throws Exception{
        try{
            JsonObject objJSON = new JsonObject(sMsg);
            String sMsgType = objJSON.getString("cmd");
            return sMsgType;
        }
        catch(Exception ex){
            throw ex;
        }
    }
    
    void processMsg(GenericData objData){
        log("Process command " + objData.cmd + " with data=" + objData.data);
        
        //route to BO
        CommunicationData objComData = new CommunicationData(objData, null);
        Main.getBOQueue().put(objComData);
        
        //receive response and return to caller depends on request...
        
    }
    class SendDataToClient implements Runnable{
        @Override
        public void run(){
            while(bIsRunning){
                BaseObject objMsg = objDataQueue.getNoWait();
                if(objMsg != null){
                    try{
                        String sDataToSend = objMsg.toExchangeDataString();
                        log(new StringBuffer("Sending ").append(sDataToSend).toString(),LogText.LOG_LEVEL_DEBUG);
                        //check if data length is valid
                        if(sDataToSend.length() < MAX_TCP_DATA_LENGTH){
                            //send data
                            sendMsg(sDataToSend);
                        }
                        else{
                            Main.reportError("CRITICAL ERROR: Exceed maximum length " + sDataToSend);
                        }
                    }
                    catch(Exception ex){
                        log("Connection " + ConnectionID + ": send data error:" + ex.toString(),LogText.LOG_LEVEL_DEBUG);    
                        //sending message error. Process here
                        shutdown();
                    }
                }
                else{
                    long lCurrentTimeInMilis = System.currentTimeMillis();
                    if((lCurrentTimeInMilis -lLastMsgTimeInMilis) >= lPingIntervalInMilis){
                        //time to PING
                        iCurrentPingCount++;
                        if(iCurrentPingCount > PingCount){
                            //ping try in vain. close the connection
                            log("Reach ping try limit. Connection closed!",LogText.LOG_LEVEL_DEBUG);
                            shutdown();
                        }
                        else{
                            try{
                            //send data
                                Ping objPing = new Ping();
                                sendMsg(objPing.toExchangeDataString());
                                log("Ping...",LogText.LOG_LEVEL_DEBUG);
                            }
                            catch(Exception ex){
                                log("Connection " + ConnectionID + ": send data error:" + ex.toString(),LogText.LOG_LEVEL_DEBUG);    
                                //sending message error. Process here
                                shutdown();
                            }
                        }    
                    }
                }
            }
        }
    }

    /**
     * @return the ConnectionID
     */
    public String getConnectionID() {
        return ConnectionID;
    }
    public DataQueue getQueue(){
        return objDataQueue;
    }
}

