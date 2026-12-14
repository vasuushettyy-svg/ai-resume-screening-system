package com.resumescreening.controller;

import com.resumescreening.dto.ChatRequest;
import com.resumescreening.dto.ChatResponse;
import com.resumescreening.service.GeminiChatbotService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/chat")
public class ChatbotController {

    private final GeminiChatbotService geminiChatbotService;

    public ChatbotController(GeminiChatbotService geminiChatbotService) {
        this.geminiChatbotService = geminiChatbotService;
    }

    @PostMapping
    public ChatResponse ask(@Valid @RequestBody ChatRequest request) {
        return geminiChatbotService.askQuestion(request.getMessage(), request.getJobDescriptionId());
    }

    @GetMapping("/status")
    public Map<String, Object> status() {
        return Map.of("geminiConfigured", geminiChatbotService.isApiKeyConfigured());
    }
}
