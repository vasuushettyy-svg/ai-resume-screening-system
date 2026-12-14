package com.resumescreening.controller;

import com.resumescreening.dto.ChatRequest;
import com.resumescreening.dto.ChatResponse;
import com.resumescreening.service.GeminiChatbotService;
import com.resumescreening.service.CurrentUser;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/chat")
public class ChatbotController {

    private final GeminiChatbotService geminiChatbotService;
    private final CurrentUser currentUser;

    public ChatbotController(GeminiChatbotService geminiChatbotService, CurrentUser currentUser) {
        this.geminiChatbotService = geminiChatbotService;
        this.currentUser = currentUser;
    }

    @PostMapping
    public ChatResponse ask(@Valid @RequestBody ChatRequest request) {
        return geminiChatbotService.askQuestion(request.getMessage(), request.getJobDescriptionId(), currentUser.require().getId());
    }

    @GetMapping("/status")
    public Map<String, Object> status() {
        return Map.of("geminiConfigured", geminiChatbotService.isApiKeyConfigured());
    }
}
