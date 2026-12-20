package com.tailtransfer.core;

import java.io.IOException;

/** 服务器返回的 HTTP 错误。 */
public class RemoteException extends IOException {
    private final int status;

    public RemoteException(int status, String message) {
        super(message);
        this.status = status;
    }

    public int getStatus() {
        return status;
    }
}
