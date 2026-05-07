/*
 * To change this license header, choose License Headers in Project Properties.
 * To change this template file, choose Tools | Templates
 * and open the template in the editor.
 */

package BO;
import data.BaseObject;

/**
 *
 * @author dacnt
 */
public class GWData extends BaseObject{
    public static final String CLASS_NAME = "GWData";
    public String sType;
    public String sAccount;
    public String sData;
    
    public GWData(String sType,String sAccount,String sData){
        setClassName(CLASS_NAME);
        this.sType  = sType;
        this.sAccount = sAccount;
        this.sData  = sData;
    }
    @Override
    public String toString(){
        StringBuilder objT = new StringBuilder();
        objT.append("{").append("\"cmd\":\"").append(sType).append("\"");
        objT.append(",\"account\":\"").append(sAccount).append("\"");
        objT.append(",\"data\":").append(sData).append("}");
        return objT.toString();
    }
}
