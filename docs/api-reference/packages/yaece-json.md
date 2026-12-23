---
description: "A small built-in JSON reader with helpers that check each value's type."
icon: brackets-curly
---

# yaece.json

YAECE reads its JSON files with this package, so it needs no extra library. The main use is [`SeasonConfig`](yaece-season.md#seasonconfig). It reads JSON but does not write it.

* [`MinimalJson`](#minimaljson): Reads JSON text and gets typed values.
* [`JsonParseException`](#jsonparseexception): Thrown for bad JSON or a bad value.

## MinimalJson

### Read text

* **`parse(json)`**: Reads any JSON value.
* **`parseObject(json)`**: Same, but the top level must be an object `{ }`.

Objects become a `Map` and arrays become a `List`. Both are read-only. Whole numbers become `Long`, and decimals or very large numbers become `Double`.

The reader is strict. Comments, trailing commas, leading zeros and extra text all throw. Very deep nesting (past 64 levels) throws too. If a key repeats, the last value wins.

### Get required values

Here `obj` is a map, `key` is the field name, and `context` is a label used in error messages. A missing or `null` value throws.

* **`requireObject(obj, key, context)`**: A nested object.
* **`requireArray(obj, key, context)`**: A list.
* **`requireString(obj, key, context)`**: Text that is not blank.
* **`requireDouble(obj, key, context)`**: A finite number.
* **`requireInt(obj, key, context)`**: A whole number that fits in an `int`. `2.0` is accepted.
* **`requireBoolean(obj, key, context)`**: `true` or `false`.
* **`requireDoubleArray(obj, key, expectedLength, context)`**: Exactly that many numbers.

### Get optional values

A missing or `null` value gives the fallback. A value of the wrong type still throws.

* **`optionalObject(obj, key, context)`**: An object, or `null`.
* **`optionalArray(obj, key, context)`**: A list, or an empty list.
* **`optionalStringList(obj, key, context)`**: A list of non-blank strings, or empty.
* **`optionalString(obj, key, defaultValue, context)`**: Text, which may be blank.
* **`optionalDouble(obj, key, defaultValue, context)`**: A number.
* **`optionalInt(obj, key, defaultValue, context)`**: A whole number.
* **`optionalBoolean(obj, key, defaultValue, context)`**: A boolean.

### Check list items

* **`asFiniteDouble(val, path)`**: Turns an item into a finite number, or throws.
* **`asObject(val, path)`**: Turns an item into an object, or throws.

## JsonParseException

A `RuntimeException`.

* **`new JsonParseException(message, line, column)`**: An error at a place in the text. The place is added to the message when `line` is above 0.
* **`new JsonParseException(message)`**: An error with no place.
* **`getLine()`**, **`getColumn()`**: Where it failed, counted from 1, or `-1`.
