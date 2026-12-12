package com.liuzhihang.doc.view.integration.impl;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParser;
import com.liuzhihang.doc.view.integration.ShowDocFacadeService;
import com.liuzhihang.doc.view.integration.UploadRejectedException;
import com.liuzhihang.doc.view.integration.dto.ShowDocUpdateRequest;
import com.liuzhihang.doc.view.integration.dto.ShowDocUpdateResponse;
import com.liuzhihang.doc.view.utils.HttpUtils;

public class ShowDocFacadeServiceImpl implements ShowDocFacadeService {
    private static final Gson gson = new GsonBuilder().serializeNulls().create();

    @Override
    public ShowDocUpdateResponse updateByApi(ShowDocUpdateRequest request) throws Exception {
        String body = HttpUtils.post(request.getShowDocUrl() + "/api/item/updateByApi", gson.toJson(request));
        try {
            var root = JsonParser.parseString(body).getAsJsonObject();
            var code = root.get("error_code");
            if (code != null && code.isJsonPrimitive() && code.getAsString().matches("-?[1-9][0-9]*")) {
                throw new UploadRejectedException();
            }
            ShowDocUpdateResponse response = gson.fromJson(root, ShowDocUpdateResponse.class);
            if ("0".equals(response.getErrorCode()) && response.getData() != null
                    && positiveId(response.getData().getItemId()) && positiveId(response.getData().getPageId())) {
                return response;
            }
        } catch (RuntimeException exception) {
            // Do not retain parser exceptions containing remote data.
        }
        throw new Exception("ShowDoc 接口响应失败或数据无效");
    }

    private static boolean positiveId(String id) {
        return id != null && Long.parseLong(id) > 0;
    }
}
