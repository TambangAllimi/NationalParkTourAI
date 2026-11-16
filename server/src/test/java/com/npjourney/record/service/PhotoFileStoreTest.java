package com.npjourney.record.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.npjourney.record.config.PhotoProperties;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

@DisplayName("PhotoFileStore — UUID 파일명 저장과 uploadDir 밖 삭제 차단")
class PhotoFileStoreTest {

    private static final byte[] BYTES = {1, 2, 3};

    @TempDir
    Path root;

    private PhotoFileStore storeAt(Path dir) {
        return new PhotoFileStore(new PhotoProperties(dir.toString(), null));
    }

    @Test
    @DisplayName("save: 없는 폴더를 만들고 /uploads/photos/{UUID}.{ext} 로 저장한다")
    void saveCreatesDirectoryAndUuidFile() throws Exception {
        Path dir = root.resolve("uploads/photos");

        String url = storeAt(dir).save(BYTES, ImageFormat.PNG);

        assertThat(url).matches("/uploads/photos/[0-9a-f-]{36}\\.png");
        assertThat(Files.readAllBytes(dir.resolve(url.substring("/uploads/photos/".length())))).isEqualTo(BYTES);
    }

    @Test
    @DisplayName("delete: 저장한 파일을 지운다")
    void deleteRemovesStoredFile() {
        PhotoFileStore store = storeAt(root);
        String url = store.save(BYTES, ImageFormat.JPEG);

        store.delete(url);

        assertThat(root.toFile().list()).isEmpty();
    }

    @Test
    @DisplayName("delete: uploadDir 밖을 가리키는 경로(../)는 지우지 않는다")
    void deleteRejectsPathOutsideUploadDir() throws Exception {
        Path dir = Files.createDirectories(root.resolve("photos"));
        Path outside = Files.writeString(root.resolve("secret.txt"), "keep");

        storeAt(dir).delete("/uploads/photos/../secret.txt");

        assertThat(outside).exists();
    }

    @Test
    @DisplayName("delete: null·다른 접두사·없는 파일은 아무 일도 하지 않는다")
    void deleteIgnoresNullForeignPrefixAndMissingFile() throws Exception {
        Path kept = Files.writeString(root.resolve("a.jpg"), "keep");
        PhotoFileStore store = storeAt(root);

        store.delete(null);
        store.delete("/other/a.jpg");
        store.delete("/uploads/photos/missing.jpg");

        assertThat(kept).exists();
    }
}
