# Contributing to YAECE

Thank you for helping. Bug reports, fixes and better docs are all welcome.

## Report a bug

Open an [issue](https://github.com/HolyArtist31656/YAECE/issues). Say what you expected and what happened. Add the output of `YaeceDiagnostic.printReport(season, engine, null)` if your code uses `YaeceEngine`.

## Change the code

You need Java 25 and git.

1. Fork the repository and create a branch. Use one branch per change.
2. Make the change, and add a test that fails without it.
3. Format the code and run every check:

   ```sh
   ./gradlew spotlessApply
   ./gradlew spotlessCheck test javadoc stagePagesSite
   sh scripts/check-docs-and-vendordep.sh
   ```

   One of the tests simulates more than a minute of robot time. It is normal that `test` takes that long.

4. Open a pull request against `main`.

## Rules for the code

- **No other libraries.** YAECE needs only WPILib 2027. Code for one motor controller, gyro or camera does not belong here.
- **Time is an input.** Decision classes take the time as a parameter. They do not call `Timer.getTimestamp()`. This way a replay gives the same result.
- **Check inputs from outside.** Camera data can be late, missing or `NaN`. Unsafe input has to lead to the safe answer.
- **Commands v3 only.** Clean up in `.whenCanceled(...)`, and not in `finally`.

## What belongs somewhere else

- **Camera pose filters**: [YALL](https://github.com/Yet-Another-Software-Suite/YALL). `YallTargetBridge` connects the two.
- **Path following**: YAPL.
- **Robot simulation**: YACS.

## Change the docs

- Write for a student who reads on a phone. Use short sentences and explain new words.
- Use plain ASCII characters. The check finds the others.
- The diagrams are in `docs/.gitbook/assets`. After a change, copy the file into the `.gitbook/assets` folder of each space that shows it.
- Add a new page to the `SUMMARY.md` of its space.
