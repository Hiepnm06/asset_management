/*
 * To change this license header, choose License Headers in Project Properties.
 * To change this template file, choose Tools | Templates
 * and open the template in the editor.
 */

package HTTPConnection;

import org.vertx.java.platform.PlatformLocator;
import org.vertx.java.platform.PlatformManager;

/**
 *
 * @author dacnt
 */
public class HttpConnector {
    public static PlatformManager pfm = PlatformLocator.factory.createPlatformManager();
    
    public static boolean validateIPAddressWithWildcard(String sEnabledIPs,String IPAddress){
        if(1==1) return true;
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


