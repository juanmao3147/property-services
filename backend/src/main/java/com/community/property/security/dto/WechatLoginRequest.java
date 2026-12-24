package com.community.property.security.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class WechatLoginRequest {

    @NotBlank(message = "微信登录凭证不能为空")
    @Size(max = 200, message = "微信登录凭证不合法")
    private String code;

    @Size(max = 50, message = "昵称长度不能超过 50 个字符")
    private String nickname;

    @Size(max = 500, message = "头像地址过长")
    private String avatarUrl;
}
