// Copyright (c) 2026 Yet Another Encounter Control Engine (YAECE) Contributors
// SPDX-License-Identifier: LGPL-3.0-or-later

package yaece.console;

import java.util.Objects;
import org.wpilib.networktables.BooleanEntry;
import org.wpilib.networktables.DoubleEntry;
import org.wpilib.networktables.DoublePublisher;
import org.wpilib.networktables.IntegerEntry;
import org.wpilib.networktables.NetworkTable;
import org.wpilib.networktables.StringEntry;

/**
 * Package-private topic backend for {@link YaeceConsoleNtBridge}, isolating WPILib {@link
 * NetworkTable} topic construction so pure-Java unit tests can verify exact NT4 topic paths and
 * live toggle updates without loading native {@code ntcore} JNI libraries.
 */
interface ConsoleTopicBackend {

  StringEntry stringEntry(String subTable, String key, String defaultValue);

  DoubleEntry doubleEntry(String subTable, String key, double defaultValue);

  IntegerEntry integerEntry(String subTable, String key, long defaultValue);

  BooleanEntry booleanEntry(String subTable, String key, boolean defaultValue);

  DoublePublisher doublePublisher(String subTable, String key);

  static ConsoleTopicBackend forNetworkTable(NetworkTable root) {
    Objects.requireNonNull(root, "root must not be null");
    return new ConsoleTopicBackend() {
      @Override
      public StringEntry stringEntry(String subTable, String key, String defaultValue) {
        return resolveTable(root, subTable).getStringTopic(key).getEntry(defaultValue);
      }

      @Override
      public DoubleEntry doubleEntry(String subTable, String key, double defaultValue) {
        return resolveTable(root, subTable).getDoubleTopic(key).getEntry(defaultValue);
      }

      @Override
      public IntegerEntry integerEntry(String subTable, String key, long defaultValue) {
        return resolveTable(root, subTable).getIntegerTopic(key).getEntry(defaultValue);
      }

      @Override
      public BooleanEntry booleanEntry(String subTable, String key, boolean defaultValue) {
        return resolveTable(root, subTable).getBooleanTopic(key).getEntry(defaultValue);
      }

      @Override
      public DoublePublisher doublePublisher(String subTable, String key) {
        return resolveTable(root, subTable).getDoubleTopic(key).publish();
      }
    };
  }

  private static NetworkTable resolveTable(NetworkTable root, String subTable) {
    return (subTable == null || subTable.isEmpty()) ? root : root.getSubTable(subTable);
  }
}
