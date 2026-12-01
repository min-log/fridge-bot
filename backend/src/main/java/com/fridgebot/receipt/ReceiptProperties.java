package com.fridgebot.receipt;

import java.nio.file.Path;
import java.time.Duration;

import jakarta.validation.constraints.NotNull;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * @param uploadDir 영수증 이미지 저장 폴더 (RECEIPT_UPLOAD_DIR, 서버는 /data/uploads)
 * @param imageRetention 이 기간이 지난 이미지는 지운다 (인식 결과는 남김)
 */
@Validated
@ConfigurationProperties("app.receipt")
public record ReceiptProperties(@NotNull Path uploadDir, @NotNull Duration imageRetention) {
}
