package com.fridgebot.receipt;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

import lombok.RequiredArgsConstructor;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * 영수증 이미지를 서버 볼륨에 저장한다 (S3는 2차).
 * 파일 이름은 매번 새로 만들어, 저장이 실패해 지울 때 다른 영수증의 파일을 건드리지 않게 한다.
 */
@Component
@RequiredArgsConstructor
@EnableConfigurationProperties(ReceiptProperties.class)
public class ReceiptImageStore {

	private final ReceiptProperties properties;

	/** @return 업로드 폴더 기준 상대 경로 (DB에 저장) */
	public String save(Long householdId, ReceiptImageType type, byte[] bytes) {
		String relative = householdId + "/" + UUID.randomUUID() + "." + type.extension();
		Path path = resolve(relative);
		try {
			Files.createDirectories(path.getParent());
			Files.write(path, bytes);
		}
		catch (IOException ex) {
			throw new UncheckedIOException(ex);
		}
		return relative;
	}

	public byte[] read(String relative) throws IOException {
		return Files.readAllBytes(resolve(relative));
	}

	public void delete(String relative) {
		try {
			Files.deleteIfExists(resolve(relative));
		}
		catch (IOException ex) {
			throw new UncheckedIOException(ex);
		}
	}

	private Path resolve(String relative) {
		Path root = properties.uploadDir().toAbsolutePath().normalize();
		Path path = root.resolve(relative).normalize();
		if (!path.startsWith(root)) {
			throw new IllegalArgumentException("업로드 폴더 밖의 경로: " + relative);
		}
		return path;
	}

}
