package com.liuzhihang.doc.view.service;

import com.intellij.openapi.progress.ProcessCanceledException;
import com.liuzhihang.doc.view.integration.UploadRejectedException;
import com.liuzhihang.doc.view.utils.HttpUtils;

/** Never retain the exception, request, credentials or remote response in a report. */
public record UploadResult(Status status, String link) {
    public enum Status { SUCCESS, FAILED, UNCERTAIN, SKIPPED }

    @Override
    public String toString() {
        return status.name();
    }

    public static UploadResult success(String link) {
        return new UploadResult(Status.SUCCESS, link);
    }

    public static UploadResult skipped() {
        return new UploadResult(Status.SKIPPED, null);
    }

    // The caller can distinguish an interrupted read from a possible remote write.
    static final class CancelledBeforeWrite extends ProcessCanceledException {}

    public static UploadResult failure(Exception error, boolean writeStarted) {
        if (error instanceof ProcessCanceledException canceled) {
            if (writeStarted && !(error instanceof HttpUtils.CancelledBeforeDispatch)) throw canceled;
            throw new CancelledBeforeWrite();
        }
        boolean rejected = error instanceof UploadRejectedException
                || error instanceof HttpUtils.HttpStatusException http && switch (http.getStatusCode()) {
                    case 400, 401, 403, 404, 405, 413, 415, 422, 429 -> true;
                    default -> false;
                };
        return new UploadResult(!writeStarted || rejected ? Status.FAILED : Status.UNCERTAIN, null);
    }
}
