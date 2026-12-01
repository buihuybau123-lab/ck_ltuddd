package com.tdtu.bankingapp.data.model;

import androidx.annotation.Nullable;

public class ChatMessage {
    private String id = "";
    private String content = "";
    private boolean fromUser = true;
    private long timestamp = System.currentTimeMillis();
    @Nullable
    private String deepLink = null;

    public ChatMessage() {
    }

    public ChatMessage(String id, String content, boolean fromUser) {
        this.id = id != null ? id : "";
        this.content = content != null ? content : "";
        this.fromUser = fromUser;
    }

    public ChatMessage(String id, String content, boolean fromUser, @Nullable String deepLink) {
        this(id, content, fromUser);
        this.deepLink = deepLink;
    }

    public String getId() { return id; }
    public void setId(String id) { this.id = id != null ? id : ""; }

    public String getContent() { return content; }
    public void setContent(String content) { this.content = content != null ? content : ""; }

    public boolean isFromUser() { return fromUser; }
    public void setFromUser(boolean fromUser) { this.fromUser = fromUser; }

    public long getTimestamp() { return timestamp; }
    public void setTimestamp(long timestamp) { this.timestamp = timestamp; }

    @Nullable
    public String getDeepLink() { return deepLink; }
    public void setDeepLink(@Nullable String deepLink) { this.deepLink = deepLink; }
}
