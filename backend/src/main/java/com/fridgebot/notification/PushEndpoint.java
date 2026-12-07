package com.fridgebot.notification;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.List;
import java.util.Locale;

/**
 * 구독 주소 검사. 서버가 이 주소로 요청을 보내므로, 브라우저 푸시 서비스 주소만 받는다
 * (아무 주소나 받으면 서버가 내부망이나 다른 곳으로 요청을 보내게 만들 수 있음).
 */
public final class PushEndpoint {

	/** Chrome·삼성 인터넷·Android(FCM), Firefox, Safari·iOS, Edge(WNS) */
	static final List<String> ALLOWED_HOSTS = List.of("fcm.googleapis.com", "push.services.mozilla.com",
			"push.apple.com", "notify.windows.com");

	private PushEndpoint() {
	}

	public static boolean isAllowed(String endpoint) {
		URI uri;
		try {
			uri = new URI(endpoint);
		}
		catch (URISyntaxException ex) {
			return false;
		}
		if (!"https".equals(uri.getScheme()) || uri.getHost() == null || uri.getRawUserInfo() != null
				|| (uri.getPort() != -1 && uri.getPort() != 443)) {
			return false;
		}
		String host = uri.getHost().toLowerCase(Locale.ROOT);
		return ALLOWED_HOSTS.stream().anyMatch(allowed -> host.equals(allowed) || host.endsWith("." + allowed));
	}

}
