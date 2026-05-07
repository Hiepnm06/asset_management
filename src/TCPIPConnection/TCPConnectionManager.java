/*
 * To change this license header, choose License Headers in Project Properties.
 * To change this template file, choose Tools | Templates
 * and open the template in the editor.
 */

package TCPIPConnection;

import DT.GW.Main;
import data.BaseObject;
import java.net.Socket;
import java.util.HashMap;
import java.util.Iterator;
import java.util.UUID;

/**
 *
 * @author dacnt
 */
public class TCPConnectionManager{
    static HashMap<String,TCPConnectionHandler> objCurrentConnectionList = new HashMap<>();;
    
    public static TCPConnectionHandler createConnection(String sIP,Socket objSocket){
        String sConnectionID = sIP + "-" + UUID.randomUUID().toString();
        
        try{
            TCPConnectionHandler objConnection = new TCPConnectionHandler(TCPConnector.objMain,
                                                                        objSocket,
                                                                        TCPConnector.objConnectionLog,
                                                                        TCPConnector.PingCount,
                                                                        TCPConnector.PingInterval,            
                                                                        sConnectionID);
            objCurrentConnectionList.put(sConnectionID, objConnection);
            return objConnection;
        }
        catch(Exception ex){
            Main.reportError("TCPConnectionManager: failed to initiate new connection:" + ex.toString());
            return null;
        }
    }
    public static void closeConnection(TCPConnectionHandler objConnection){
        String sID = objConnection.getConnectionID();
        objCurrentConnectionList.remove(sID);
    }
    public static void broadcast(BaseObject objData){
        Iterator<TCPConnectionHandler> objIt = objCurrentConnectionList.values().iterator();
        while(objIt.hasNext()){
            TCPConnectionHandler objConnection = objIt.next();
            try{
                objConnection.getQueue().put(objData);
            }
            catch(Exception ex){
                
            }
        }
        
    }
}
