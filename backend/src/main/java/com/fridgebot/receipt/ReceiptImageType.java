package com.fridgebot.receipt;

import java.util.Arrays;
import java.util.Optional;

import org.springframework.util.MimeType;
import org.springframework.util.MimeTypeUtils;

/**
 * 받는 이미지 형식. 요청의 Content-Type은 믿지 않고 파일 앞부분(매직 넘버)으로 판단한다.
 * HEIC는 Claude가 읽지 못해 받지 않는다. iPhone은 웹 업로드 시 JPEG로 바꿔 보낸다 (ADR 0016).
 */
public enum ReceiptImageType {

	JPEG("jpg", MimeTypeUtils.IMAGE_JPEG), PNG("png", MimeTypeUtils.IMAGE_PNG),
	WEBP("webp", MimeType.valueOf("image/webp"));

	private final String extension;

	private final MimeType mimeType;

	ReceiptImageType(String extension, MimeType mimeType) {
		this.extension = extension;
		this.mimeType = mimeType;
	}

	public String extension() {
		return extension;
	}

	public MimeType mimeType() {
		return mimeType;
	}

	public static Optional<ReceiptImageType> detect(byte[] bytes) {
		if (startsWith(bytes, 0, 0xFF, 0xD8, 0xFF)) {
			return Optional.of(JPEG);
		}
		if (startsWith(bytes, 0, 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A)) {
			return Optional.of(PNG);
		}
		if (startsWith(bytes, 0, 'R', 'I', 'F', 'F') && startsWith(bytes, 8, 'W', 'E', 'B', 'P')) {
			return Optional.of(WEBP);
		}
		return Optional.empty();
	}

	public static Optional<ReceiptImageType> fromPath(String path) {
		return Arrays.stream(values()).filter(type -> path.endsWith("." + type.extension)).findFirst();
	}

	private static boolean startsWith(byte[] bytes, int offset, int... expected) {
		if (bytes.length < offset + expected.length) {
			return false;
		}
		for (int i = 0; i < expected.length; i++) {
			if ((bytes[offset + i] & 0xFF) != expected[i]) {
				return false;
			}
		}
		return true;
	}

}
