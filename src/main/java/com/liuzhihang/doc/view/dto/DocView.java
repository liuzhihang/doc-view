package com.liuzhihang.doc.view.dto;

import com.intellij.psi.PsiClass;
import com.intellij.psi.PsiMethod;
import com.liuzhihang.doc.view.enums.ContentTypeEnum;
import com.liuzhihang.doc.view.enums.FrameworkEnum;
import lombok.Data;

import java.util.List;

/**
 * 文档参数
 *
 * @author liuzhihang
 * @date 2020/2/28 10:32
 */
@Data
public class DocView {

    /**
     * 当前接口所在的类
     */
    private PsiClass psiClass;

    /**
     * 当前接口的方法
     */
    private PsiMethod psiMethod;

    /**
     * 文档标题, 方法所属的类
     */
    private String docTitle;

    /** Ordinary class Javadoc after its title, independent of the method description. */
    private String classDesc;

    /**
     * 接口方法所属类的标签
     * <p>
     * swagger @Api(tags = {"用户接口相关", "用户11"})
     * swagger3 @Tags
     */
    private String[] classTags;

    /**
     * 接口方法的标签
     * <p>
     * swagger @ApiOperation(value = "查询用户", tags = "用户接口 xxx")
     * swagger3 @Operation(summary = "用户接口 1", tags = "测试")
     */
    private String[] tags;

    /**
     * 文档名称
     */
    private String name;

    /** 仅在整类文档重名时保留业务标题，预览无需推测导出后缀。 */
    private String originalName;

    public String getDisplayName() {
        return originalName == null ? name : originalName;
    }

    /**
     * 文档描述
     */
    private String desc;

    /** 方法 Javadoc 声明的生效时间。 */
    private String since;

    /** 方法 Javadoc 声明的接口版本。 */
    private String version;

    /**
     * 环境地址
     */
    private List<String> domain;

    /**
     * 接口地址
     */
    private String path;

    /** Dubbo 方法的完整身份，在读取 PSI 时捕获，上传时不再访问源码。 */
    private String apiIdentity;

    /**
     * 请求方式 GET POST PUT DELETE HEAD OPTIONS PATCH
     */
    private String method;

    /**
     * 变动说明
     */
    private String changeLog;

    /**
     * headers
     */
    private List<Header> headerList;

    /**
     * 请求参数
     */
    private Body reqBody = new Body();

    /**
     * 返回参数
     */
    private Body respBody = new Body();

    /**
     * 请求参数
     */
    private List<Param> reqParamList;

    /**
     * body 参数
     */
    private String reqBodyExample;

    /**
     * form 参数
     */
    private String reqFormExample;

    /**
     * 请求参数类型 json/form
     */
    private ContentTypeEnum contentType;

    /**
     * 返回参数
     */
    private String respExample;

    /**
     * 备注
     */
    private String remark;

    private FrameworkEnum type;

    public DocView(String name) {
        this.name = name;
    }

    public DocView() {
    }

}
