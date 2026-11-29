# `yaece.json`

Public API types in `yaece.json` (2 types).

## `JsonParseException` (`class`)

Unchecked exception thrown when `MinimalJson` encounters malformed JSON syntax or a missing or mistyped field.

**Key constructors and methods:**

- `JsonParseException(String message, int line, int column)`
- `JsonParseException(String message)`
- `int getLine()`
- `int getColumn()`

## `MinimalJson` (`class`)

Zero-dependency, strict RFC 8259 JSON parser and typed accessor utility for YAECE. Designed to avoid third-party runtime JARs (such as Jackson or Gson) on the 2 GB SystemCore.

**Key constructors and methods:**

- `Object parse(String json)`
- `Map<String, Object> parseObject(String json)`
- `Map<String, Object> requireObject( Map<String, Object> obj, String key, String context)`
- `Map<String, Object> optionalObject( Map<String, Object> obj, String key, String context)`
- `List<Object> requireArray(Map<String, Object> obj, String key, String context)`
- `List<Object> optionalArray(Map<String, Object> obj, String key, String context)`
- `List<String> optionalStringList( Map<String, Object> obj, String key, String context)`
- `String requireString(Map<String, Object> obj, String key, String context)`
- `String optionalString( Map<String, Object> obj, String key, String defaultValue, String context)`
- `double requireDouble(Map<String, Object> obj, String key, String context)`
- `double optionalDouble( Map<String, Object> obj, String key, double defaultValue, String context)`
- `int requireInt(Map<String, Object> obj, String key, String context)`
- `int optionalInt( Map<String, Object> obj, String key, int defaultValue, String context)`
- `boolean requireBoolean(Map<String, Object> obj, String key, String context)`
- `boolean optionalBoolean( Map<String, Object> obj, String key, boolean defaultValue, String context)`
- `double asFiniteDouble(Object val, String path)`
- `double[] requireDoubleArray( Map<String, Object> obj, String key, int expectedLength, String context)`
- `Map<String, Object> asObject(Object val, String path)`
