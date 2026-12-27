package com.liuzhihang.doc.view.integration;

/** A platform explicitly declined a write. Malformed replies do not establish this. */
public final class UploadRejectedException extends Exception {
    public UploadRejectedException() {
        super("Upload rejected");
    }
}
