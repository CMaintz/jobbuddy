package com.autoapplicant.adapter.render;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.FileInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

class TypstWorkspaceTest {

    private static final long HOLD_MILLIS = 300;

    /**
     * Bug caught: close gives up after one pass, so a file a just-killed Typst still holds open
     * leaves the workspace (and the CV in it) behind in the temp directory. Windows only: there
     * an open file cannot be deleted, while elsewhere the delete succeeds at once.
     */
    @Test
    @EnabledOnOs(OS.WINDOWS)
    void fileHeldOpenBrieflyIsStillDeleted(@TempDir Path parent) throws Exception {
        TypstWorkspace workspace = TypstWorkspace.create(parent);
        Files.writeString(workspace.dataFile(), "{\"name\":\"Jane Doe\"}");
        // FileInputStream opens without FILE_SHARE_DELETE, so Windows refuses the delete until it closes.
        FileInputStream held = new FileInputStream(workspace.dataFile().toFile());
        Thread release = Thread.ofVirtual().start(() -> closeAfterHold(held));

        workspace.close();
        release.join();

        assertThat(parent).isEmptyDirectory();
    }

    private static void closeAfterHold(FileInputStream held) {
        try (held) {
            Thread.sleep(HOLD_MILLIS);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
