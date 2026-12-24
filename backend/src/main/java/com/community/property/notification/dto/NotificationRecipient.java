package com.community.property.notification.dto;

import lombok.Data;

@Data
public class NotificationRecipient {

    private Long id;
    private String openid;
    private String realName;
    private String nickname;
}
