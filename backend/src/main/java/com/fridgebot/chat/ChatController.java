package com.fridgebot.chat;

import com.fridgebot.auth.CurrentUserId;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/chat")
@RequiredArgsConstructor
public class ChatController {

	private final ChatService chatService;

	/**
	 * 냉장고·식비 질문에 답한다. conversationId는 화면이 대화를 열 때 만든 UUID (창을 닫으면 새로 만든다).
	 * 답할 수 없으면 200에 source FALLBACK. 하루 횟수를 넘으면 429 AI_DAILY_LIMIT
	 */
	@PostMapping
	public ChatViews.Answer chat(@CurrentUserId Long userId, @Valid @RequestBody ChatRequest request) {
		return chatService.answer(userId, request.conversationId(), request.message().strip());
	}

	public record ChatRequest(
			@NotBlank @Pattern(regexp = "[0-9a-fA-F-]{36}") String conversationId,
			@NotBlank @Size(max = 200) String message) {
	}

}
