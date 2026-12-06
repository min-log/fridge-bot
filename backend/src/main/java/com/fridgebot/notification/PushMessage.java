package com.fridgebot.notification;

/**
 * 서비스 워커가 받아 보여 주는 알림 내용 (frontend/public/push-sw.js).
 *
 * @param tag 같은 tag의 알림은 새 알림이 이전 것을 바꾼다 (하루 한 번 오는 알림이 쌓이지 않게)
 * @param url 알림을 누르면 열 화면
 */
public record PushMessage(String title, String body, String tag, String url) {
}
