/*
 * To change this license header, choose License Headers in Project Properties.
 * To change this template file, choose Tools | Templates
 * and open the template in the editor.
 */
package data;

/**
 *
 * @author Admin
 */
public class Response extends BaseObject{
    public int rc;
    public String rs;
    public String data;
    
    public Response(int rc, String rs, String data){
        setClassName("Response");
        this.rc = rc;
        this.rs = rs;
        this.data = data;
    }
}
