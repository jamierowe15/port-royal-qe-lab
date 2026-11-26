package com.portroyal.ims;

/** Thrown for programming errors that IMS reports with a status code (AJ, AD ...). */
public class DliException extends Exception {
    private final String status;

    public DliException(String status, String message) {
        super(status + ": " + message);
        this.status = status;
    }

    public String getStatus() {
        return status;
    }
}
