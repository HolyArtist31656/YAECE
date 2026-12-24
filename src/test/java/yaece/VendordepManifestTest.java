// Copyright (c) 2026 Nathan Moe / FRC Team 2181 GEARS
// SPDX-License-Identifier: LGPL-3.0-or-later

package yaece;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;
import org.junit.jupiter.api.Test;

/** Regression test ensuring vendordeps/yaece_commands3.json stays valid for consumers. */
class VendordepManifestTest {
  @Test
  void vendordepManifestMatchesGradlePropertiesAndValidGroupId() throws IOException {
    Properties props = new Properties();
    try (var reader = Files.newBufferedReader(Path.of("gradle.properties"))) {
      props.load(reader);
    }
    String expectedVersion = props.getProperty("yaeceVersion");
    assertNotEquals(null, expectedVersion, "yaeceVersion must be defined in gradle.properties");

    String json = Files.readString(Path.of("vendordeps/yaece_commands3.json"));
    assertFalse(
        json.contains("\"groupId\": \"publishing\""),
        "vendordep groupId must never be the broken placeholder 'publishing'");
    assertTrue(
        json.contains("\"groupId\": \"io.github.holyartist31656.yaece\""),
        "vendordep groupId must match Maven publishing coordinates");
    assertTrue(
        json.contains("\"artifactId\": \"yaece-commands3\""),
        "vendordep artifactId must match published artifact");
    assertTrue(
        json.contains("\"version\": \"" + expectedVersion + "\""),
        "vendordep version must match yaeceVersion in gradle.properties");
    assertTrue(
        json.contains("\"wpilibVersion\": \"2027.1-1\""),
        "vendordep wpilibVersion must match GradleRIO 2027.1-1.0-beta requirement");
    assertFalse(
        json.contains("\"wpilibYear\"") || json.contains("\"frcYear\""),
        "GradleRIO 2027.1-1.0-beta refuses a vendordep that still has wpilibYear");
  }
}
