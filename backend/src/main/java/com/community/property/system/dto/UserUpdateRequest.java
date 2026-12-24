package com.community.property.system.dto;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonSetter;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.util.List;

/**
 * 更新用户请求：全部字段可选，未提供（或未显式传 null）的字段保持原值。
 * username / password 不在此接口的可修改范围内。
 */
@Data
public class UserUpdateRequest {

    @Size(max = 50, message = "姓名长度不能超过50个字符")
    private String realName;

    @JsonIgnore
    private boolean realNamePresent;

    @Size(max = 50, message = "昵称长度不能超过50个字符")
    private String nickname;

    @JsonIgnore
    private boolean nicknamePresent;

    @Size(max = 20, message = "手机号长度不能超过20个字符")
    private String phone;

    @JsonIgnore
    private boolean phonePresent;

    @Email(message = "邮箱格式不正确")
    @Size(max = 100, message = "邮箱长度不能超过100个字符")
    private String email;

    @JsonIgnore
    private boolean emailPresent;

    @Size(max = 500, message = "头像地址长度不能超过500个字符")
    private String avatarUrl;

    @JsonIgnore
    private boolean avatarUrlPresent;

    private Long communityId;

    @JsonIgnore
    private boolean communityIdPresent;

    @Size(min = 1, message = "角色不能为空")
    private List<String> roleCodes;

    @Min(value = 0, message = "状态只能为0或1")
    @Max(value = 1, message = "状态只能为0或1")
    private Integer status;

    @JsonSetter("realName")
    public void setRealName(String realName) {
        this.realName = realName;
        this.realNamePresent = true;
    }

    @JsonSetter("nickname")
    public void setNickname(String nickname) {
        this.nickname = nickname;
        this.nicknamePresent = true;
    }

    @JsonSetter("phone")
    public void setPhone(String phone) {
        this.phone = phone;
        this.phonePresent = true;
    }

    @JsonSetter("email")
    public void setEmail(String email) {
        this.email = email;
        this.emailPresent = true;
    }

    @JsonSetter("avatarUrl")
    public void setAvatarUrl(String avatarUrl) {
        this.avatarUrl = avatarUrl;
        this.avatarUrlPresent = true;
    }

    @JsonSetter("communityId")
    public void setCommunityId(Long communityId) {
        this.communityId = communityId;
        this.communityIdPresent = true;
    }
}
