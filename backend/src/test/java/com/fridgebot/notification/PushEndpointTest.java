package com.fridgebot.notification;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class PushEndpointTest {

	@Test
	void onlyBrowserPushServicesOverHttps() {
		assertThat(PushEndpoint.isAllowed("https://fcm.googleapis.com/fcm/send/abc")).isTrue();
		assertThat(PushEndpoint.isAllowed("https://updates.push.services.mozilla.com/wpush/v2/abc")).isTrue();
		assertThat(PushEndpoint.isAllowed("https://web.push.apple.com/abc")).isTrue();
		assertThat(PushEndpoint.isAllowed("https://wns2-pn1p.notify.windows.com/w/?token=abc")).isTrue();

		assertThat(PushEndpoint.isAllowed("http://fcm.googleapis.com/fcm/send/abc")).isFalse();
		assertThat(PushEndpoint.isAllowed("https://fcm.googleapis.com.evil.example/abc")).isFalse();
		assertThat(PushEndpoint.isAllowed("https://evilfcm.googleapis.com.example/abc")).isFalse();
		assertThat(PushEndpoint.isAllowed("https://user@fcm.googleapis.com/abc")).isFalse();
		assertThat(PushEndpoint.isAllowed("https://fcm.googleapis.com:8443/abc")).isFalse();
		assertThat(PushEndpoint.isAllowed("https://169.254.169.254/latest")).isFalse();
		assertThat(PushEndpoint.isAllowed("not a url")).isFalse();
	}

}
