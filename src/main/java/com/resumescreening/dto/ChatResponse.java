package com.resumescreening.dto;

public class ChatResponse {
    private String reply;
    private boolean geminiActive;
    private String modelUsed;

    public ChatResponse() {}

    public ChatResponse(String reply, boolean geminiActive, String modelUsed) {
        this.reply = reply;
        this.geminiActive = geminiActive;
        this.modelUsed = modelUsed;
    }

    public String getReply() { return reply; }
    public void setReply(String reply) { this.reply = reply; }

    public boolean isGeminiActive() { return geminiActive; }
    public void setGeminiActive(boolean geminiActive) { this.geminiActive = geminiActive; }

    public String getModelUsed() { return modelUsed; }
    public void setModelUsed(String modelUsed) { this.modelUsed = modelUsed; }
}
