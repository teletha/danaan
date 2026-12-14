/*
 * Copyright (C) 2026 The DANAAN Development Team
 *
 * Licensed under the MIT License (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *          https://opensource.org/licenses/MIT
 */
package tuatha.de.danaan.media;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class AiImageEditorTest {

    @TempDir
    Path folder;

    @Test
    void theEditedCopyNeverOverwritesAnEarlierOne() throws Exception {
        assertEquals(folder.resolve("IMG_0001_edited.png"), AiImageEditor.nextTarget(folder, "IMG_0001", "png"));

        Files.write(folder.resolve("IMG_0001_edited.png"), new byte[0]);
        assertEquals(folder.resolve("IMG_0001_edited_2.png"), AiImageEditor.nextTarget(folder, "IMG_0001", "png"));

        // Only the instruction survives: the next edit must still avoid reusing its name.
        Files.write(folder.resolve("IMG_0001_edited_2.txt"), new byte[0]);
        assertEquals(folder.resolve("IMG_0001_edited_3.png"), AiImageEditor.nextTarget(folder, "IMG_0001", "png"));
    }

    @Test
    void theInstructionFileSharesTheStemOfTheImage() {
        assertEquals(folder.resolve("IMG_0001_edited.txt"),
                AiImageEditor.instructionFile(folder.resolve("IMG_0001_edited.png")));
        assertEquals(folder.resolve("plain.txt"), AiImageEditor.instructionFile(folder.resolve("plain")));
    }

    @Test
    void theBaseNameDropsOnlyTheExtension() {
        assertEquals("IMG_1234", AiImageEditor.baseName("IMG_1234.JPG"));
        assertEquals("noext", AiImageEditor.baseName("noext"));
        assertEquals("archive.tar", AiImageEditor.baseName("archive.tar.gz"));
        assertEquals("photo", AiImageEditor.baseName(null));
    }

    @Test
    void thePromptNamesBothFilesAndCarriesTheInstruction() {
        String prompt = AiImageEditor.prompt("input.jpg", "output.png", "空を青く、全体を明るく");
        assertTrue(prompt.contains("input.jpg"));
        assertTrue(prompt.contains("output.png"));
        assertTrue(prompt.contains("空を青く、全体を明るく"));
    }

    @Test
    void theCommandRunsOpenCodeUnattended() {
        List<String> command = AiImageEditor.command("opencode", "provider/model", "hello");
        assertTrue(command.containsAll(List.of("run", "--auto", "--model", "provider/model")));
        assertEquals("hello", command.get(command.size() - 1));

        assertFalse(AiImageEditor.command("opencode", "", "hello").contains("--model"));
    }
}
