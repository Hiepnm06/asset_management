package com.vn.boltx.gateway.dto.internal;

import com.fasterxml.jackson.databind.node.ObjectNode;

public class BackQueryProcessRequest {
    private String cmd;
    private String group;
    private String email;
    private ObjectNode data;

    public BackQueryProcessRequest() {
    }

    public BackQueryProcessRequest(String user, String cmd, String group, ObjectNode param_header, ObjectNode data) {
        this.cmd = cmd;
        this.group = group;
        this.data = data;
    }

    public BackQueryProcessRequest(String user, String cmd, String group, String session,
                                   ObjectNode param_header, ObjectNode data) {
        this.cmd = cmd;
        this.group = group;
        this.data = data;
    }

    public String cmd() {
        return cmd;
    }

    public String group() {
        return group;
    }

    public String email() {
        return email;
    }

    public ObjectNode data() {
        return data;
    }

    public String getCmd() {
        return cmd;
    }

    public void setCmd(String cmd) {
        this.cmd = cmd;
    }

    public String getGroup() {
        return group;
    }

    public void setGroup(String group) {
        this.group = group;
    }

    public void setEmail(String email) {
        this.email = email;
    }

    public ObjectNode getData() {
        return data;
    }

    public void setData(ObjectNode data) {
        this.data = data;
    }
}
