/*
 * To change this license header, choose License Headers in Project Properties.
 * To change this template file, choose Tools | Templates
 * and open the template in the editor.
 */

package BO;

import Monitoring.Monitor;
import Utils.MsgQueue.CommunicationData;
import Utils.MsgQueue.CommunicationDataQueue;
import Utils.MsgQueue.DataQueue;
import DT.GW.Main;
import data.BaseObject;
import data.GenericData;
import data.Response;
import java.sql.CallableStatement;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.sql.Types;
import java.util.Properties;
import log.LogText;
import log.LogText2;
import oracle.jdbc.OracleConnection;
import oracle.jdbc.OracleDriver;
import oracle.jdbc.OracleTypes;

/**
 *
 * @author dacnt
 */
public class BOHandler implements Runnable{
    Main objMain;
    LogText2 objLog;
    int iThreadNo;
    String sURL;
    String sUserName;
    String sPassword;
    OracleConnection objConnection;
    CommunicationDataQueue objComDataQueue;
    boolean bIsRunning;
    boolean bIsConnected;
    int iComponentID;
    
    public BOHandler(Main objMain,
                     LogText2 objLog,
                     int iThreadNo,
                     String sURL, 
                     String sUserName, 
                     String sPassword,
                     CommunicationDataQueue objComDataQueue,
                     int iComponentID){
        this.objMain = objMain;
        this.objLog = objLog;
        this.iThreadNo  = iThreadNo + 1;
        this.sURL   = sURL;
        this.sUserName = sUserName;
        this.sPassword  = sPassword;
        this.objComDataQueue = objComDataQueue;
        bIsRunning = true;
        this.iComponentID = iComponentID;
    }
    public void shutdown(){
        bIsRunning = false;
        closeConnection();
        
    }
    public boolean isDBConnected(){
        return bIsConnected;
    }
    void closeConnection(){
        if(objConnection!= null){
            try{
                objConnection.close();
            }
            catch(SQLException ex){
                
            }
        }
    }
    void log(String sMsg){
        objLog.log(sMsg);
    }
    void log(String sMsg,int iLogLeve){
        objLog.log(sMsg, iLogLeve);
    }
    OracleConnection connect() throws SQLException {
        OracleDriver dr = new OracleDriver();
        Properties prop = new Properties();
        prop.setProperty("user", sUserName);
        prop.setProperty("password", sPassword);
        prop.setProperty(OracleConnection.CONNECTION_PROPERTY_THIN_NET_CONNECT_TIMEOUT, "30000");
        
        OracleConnection objTmpConnection = (OracleConnection) dr.connect(sURL, prop);
        if(objTmpConnection == null){
            throw new SQLException("Not able to connect to Oracle");
        }
        else return objTmpConnection;
    }
    
    @Override
    public void run(){
        log(new StringBuffer("BOHandler[").append(iThreadNo).append("] is starting...").toString());
        bIsConnected = false;
        while(bIsRunning){
            while(!bIsConnected){
                objConnection = null;
                try{
                    log(new StringBuffer("BOHandler[").append(iThreadNo).append("] connecting to ").append(sURL).toString());
                    objConnection = connect();
                    log(new StringBuffer("BOHandler[").append(iThreadNo).append("] is connected!").toString());
                    bIsConnected = true;
                    Monitor.reportStatus(iComponentID, true, "BO");
                }
                catch(SQLException ex){
                    bIsConnected = false;
                    Main.reportError(new StringBuffer("BOHandler[").append(iThreadNo).append("] error:").append(ex.toString()).toString());
                    try{
                        Thread.sleep(1000);
                    }
                    catch(InterruptedException exx){}
                }
            }
            CommunicationData objComData = objComDataQueue.getNoWait();
            if(objComData == null){
                try{
                    objConnection.pingDatabase();
                    log("PING...");
                }
                catch(SQLException ex){
                    //reconnect to DB
                    closeConnection();
                    bIsConnected = false;
                }
            }
            else{
                handleMsg(objComData);
            }
        }//of while
        log(new StringBuffer("BOHandler[").append(iThreadNo).append("] quitted!").toString());
    }//of run
    void handleMsg(CommunicationData objComData){
        BaseObject objData = objComData.getBaseObjecData();
        
        switch(objData.getClassName()){
            case GenericData.CLASS_NAME -> processBOQuery((GenericData)objData);
            default -> {
            }
        }
    }
    
    void processBOQuery(GenericData objQueryData){
        int iResultCode =-1 ;
        String sResultCode="";
        String sReturnData="";
        
        long lBegin = System.currentTimeMillis();
        
        String exec_plsql_proc;
        
        log("BO->" + objQueryData.data);
        
        exec_plsql_proc= 
            "BEGIN " + 
               "CORE_REQUEST.update_request(" +
                    "pi_str_data => :pi_str_data" +
                    ",po_int_result_code => :po_int_result_code" +
                    ",po_str_result_msg => :po_str_result_msg" +
                    ");" + 
            "END;";
                
        CallableStatement callProc = null;        
        try{
            callProc = objConnection.prepareCall(exec_plsql_proc);
            callProc.setString(1,objQueryData.data);
            callProc.registerOutParameter(2, Types.INTEGER);
            callProc.registerOutParameter(3, Types.VARCHAR);
            
            callProc.executeUpdate();
            iResultCode = callProc.getInt(2);
            sResultCode = callProc.getString(3);
        }
        catch(Exception exx){
            iResultCode = -1;
            sResultCode = exx.toString();
            sReturnData = "[]";
            Main.reportError(new StringBuffer("BOHandler[").append(iThreadNo).append("] get query error:").append(sResultCode).toString());
            bIsConnected = false;
            closeConnection();
        }
        finally {
            if(callProc != null){
                try{
                    callProc.close();
                }
                catch(SQLException ex){
                    System.out.println("Error:" + ex.toString());
                }
            }
        }
        
        long lEnd = System.currentTimeMillis();
        
        log("BO->" + objQueryData.data + "rc=" + iResultCode + " rs=" + sResultCode + " data=" + sReturnData + " in " + (lEnd-lBegin));
    }
    
    String getData(ResultSet objResult) throws Exception{
        int[] arColType = null;
        String[] arColNames=null;
        
        StringBuilder sResult = new StringBuilder();
        try{
            ResultSetMetaData objMetaData = objResult.getMetaData();
            arColType = new int[objMetaData.getColumnCount()];
            int iColCount = objMetaData.getColumnCount();
            arColNames = new String[iColCount];
            for(int i=0;i<iColCount;i++){
                arColType[i] = objMetaData.getColumnType(i+1);
                arColNames[i]= objMetaData.getColumnName(i+1);
            }
            while(objResult.next()){
                StringBuilder sItemValue = new StringBuilder();
                String sColName;
                
                sResult.append("{");
                //get data 
                for(int i=1;i<=arColType.length;i++){
                    sColName = arColNames[i-1];
                    sItemValue.append("\"").append(sColName).append("\":");
                    switch(arColType[i-1]){
                        case Types.NULL -> sItemValue.append("null");
                        case Types.CHAR, Types.VARCHAR, Types.DATE -> {    
                            String sTemp = objResult.getString(i);
                            if(sTemp != null) sTemp=sTemp.trim();
                            sItemValue.append("\"").append(sTemp).append("\"");
                        }
                        case Types.TINYINT, Types.INTEGER, Types.SMALLINT, Types.BIGINT -> sItemValue.append(objResult.getLong(i));
                        case Types.BOOLEAN -> sItemValue.append(objResult.getBoolean(i));
                        case Types.NUMERIC, Types.DOUBLE -> sItemValue.append(objResult.getDouble(i));
                        case Types.FLOAT -> sItemValue.append(objResult.getFloat(i));
                        default -> sItemValue.append(objResult.getString(i));
                    }
                    sItemValue.append(",");
                }//of for
                if(sItemValue.toString().endsWith(",")){
                    sResult.append(sItemValue.substring(0,sItemValue.length() -1)).append("},");
                }
                else{
                    sResult.append(sItemValue).append("},");
                }
            }//of while
            objResult.close();
            String sData = sResult.toString();
            if(sData.endsWith(",")){
                sData = sData.substring(0,sData.length()-1);
            }
            sData = "[" + sData + "]";
            
            log(sData,LogText.LOG_LEVEL_DEBUG);
            return sData;
        }
        catch(SQLException ex){
            throw ex;
        }
    }
}
