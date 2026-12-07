package com.fridgebot.notification;

import java.util.Map;

import com.fridgebot.auth.CurrentUserId;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/push")
@RequiredArgsConstructor
public class PushController {

	private final VapidKeys vapidKeys;

	private final PushService pushService;

	/** 브라우저가 구독할 때 넘기는 applicationServerKey */
	@GetMapping("/vapid-public-key")
	public Map<String, String> vapidPublicKey() {
		return Map.of("publicKey", vapidKeys.publicKey());
	}

	/** 본문은 브라우저 PushSubscription.toJSON() 그대로 */
	@PostMapping("/subscriptions")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void subscribe(@CurrentUserId Long userId, @Valid @RequestBody SubscribeRequest request) {
		pushService.subscribe(userId, request.endpoint(), request.keys().p256dh(), request.keys().auth());
	}

	@DeleteMapping("/subscriptions")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void unsubscribe(@CurrentUserId Long userId, @Valid @RequestBody UnsubscribeRequest request) {
		pushService.unsubscribe(userId, request.endpoint());
	}

	/** 내 기기로 시험 알림을 보낸다. 받은 기기 수 */
	@PostMapping("/test")
	public Map<String, Integer> test(@CurrentUserId Long userId) {
		return Map.of("sent", pushService.sendTest(userId));
	}

	public record SubscribeRequest(@NotBlank @Size(max = 1000) String endpoint, @NotNull @Valid Keys keys) {

		public record Keys(@NotBlank @Size(max = 100) String p256dh, @NotBlank @Size(max = 50) String auth) {
		}

	}

	public record UnsubscribeRequest(@NotBlank @Size(max = 1000) String endpoint) {
	}

}
