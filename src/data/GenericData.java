/*
 * To change this license header, choose License Headers in Project Properties.
 * To change this template file, choose Tools | Templates
 * and open the template in the editor.
 */
package data;

import org.vertx.java.core.json.JsonObject;

/**
 *
 * @author Admin
 */
public class GenericData extends BaseObject{
    public static final String CLASS_NAME = "GenericData";

    public String cmd;
    public String data;
    
    public GenericData(){
        setClassName(CLASS_NAME);
        cmd = "";
        data= null;
    }
    public static GenericData parse(String sMsg){
        try{
            JsonObject objJSON = new JsonObject(sMsg);
            GenericData objT = new GenericData();

            objT.cmd = objJSON.getString("cmd");
            JsonObject objData = objJSON.getObject("data");
            objT.data = objData.toString();
            return objT;
        }
        catch(Exception ex){
            throw ex;
        }
    }
}
