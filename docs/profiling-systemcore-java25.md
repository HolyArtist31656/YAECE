# Profiling YAECE on SystemCore with Java 25

Bench procedure for a 4 GB SystemCore (ARM64). Profile on the bench with the robot secured, never
on the field during a match. Copy recordings back to a laptop for analysis.

The commands below have not been validated on SystemCore hardware by this project. Replace the
`<...>` placeholders, and run each **Check it** step before you trust the numbers.

## What the CI harness covers

`YaeceZeroGcTickAllocationTest` warms up for 3,000 ticks, then measures 1,000 ticks (20 s at 50 Hz).

```sh
./gradlew test --tests yaece.tactics.YaeceZeroGcTickAllocationTest --rerun --no-daemon
grep -h "WAY-05" build/test-results/test/*.xml
```

| Path | Assertion |
| --- | --- |
| Engine tick, offense and defense | p99 at most 64 KiB per tick, no growth between halves |
| World model tick | p99 at most 24 KiB per tick, no growth between halves |
| Engine read accessors | exactly 0 B |
| Tick latency | median at most 5 ms, p99 at most 20 ms |

A full tick is **not** zero-allocation: it publishes immutable snapshots, poses and recommendation
text. The budgets are regression ceilings for a desktop or CI JVM. Desktop latency says nothing about
SystemCore latency, so measure on the target with the steps below.

## 1. JVM flags

Compact object headers (JEP 519) are a product feature in Java 25, so no unlock flag is needed:

```sh
java -XX:+UseCompactObjectHeaders -XX:+PrintFlagsFinal -version | grep UseCompactObjectHeaders
```

Add `-XX:+UseCompactObjectHeaders` to the JVM arguments in your robot project's deploy
configuration. To log GC pauses during the same run, also add:

```text
-Xlog:gc*:file=/tmp/gc.log:time,uptime,level,tags
```

**Check it:** with the robot program running, `jcmd <pid> VM.flags` lists
`+UseCompactObjectHeaders`. Record a baseline without the flag too, and compare the two.

## 2. JDK Flight Recorder

Start a recording with the program (160 s covers one match length):

```text
-XX:StartFlightRecording=settings=profile,duration=160s,filename=/tmp/yaece.jfr
```

Or attach to a running program:

```sh
jcmd <pid> JFR.start name=yaece settings=profile duration=160s filename=/tmp/yaece.jfr
jcmd <pid> JFR.check
```

Analyze on a laptop with JDK 25:

```sh
scp <user>@<systemcore-address>:/tmp/yaece.jfr .
jfr summary yaece.jfr
jfr view allocation-by-class yaece.jfr
jfr view allocation-by-site yaece.jfr
jfr view gc-pauses yaece.jfr
jfr view hot-methods yaece.jfr
jfr print --events jdk.ObjectAllocationSample,jdk.GarbageCollection yaece.jfr
```

Allocation events are sampled. Use them to find allocation sites, not to count exact bytes.

**Check it:** `jfr summary` shows a non-zero count for `jdk.ObjectAllocationSample`.

## 3. JMH with `-prof gc`

YAECE has no JMH source set and adds no runtime dependency. Build a throwaway benchmark in
`build/bench` on the laptop, then copy it to SystemCore.

Collect the YAECE jar and its test runtime jars:

```sh
cat > /tmp/bench-libs.init.gradle <<'EOF'
allprojects {
  afterEvaluate { p ->
    if (p.plugins.hasPlugin('java-library')) {
      p.tasks.register('copyBenchLibs', Copy) {
        from p.tasks.named('jar')
        from p.configurations.testRuntimeClasspath
        into p.layout.buildDirectory.dir('bench/lib')
      }
    }
  }
}
EOF
./gradlew -I /tmp/bench-libs.init.gradle copyBenchLibs --no-daemon

M=https://repo1.maven.org/maven2
curl -fL --output-dir build/bench/lib \
  -O $M/org/openjdk/jmh/jmh-core/1.37/jmh-core-1.37.jar \
  -O $M/org/openjdk/jmh/jmh-generator-annprocess/1.37/jmh-generator-annprocess-1.37.jar \
  -O $M/net/sf/jopt-simple/jopt-simple/5.0.4/jopt-simple-5.0.4.jar \
  -O $M/org/apache/commons/commons-math3/3.6.1/commons-math3-3.6.1.jar
```

Write the benchmark:

```sh
mkdir -p build/bench/src/bench build/bench/classes
cat > build/bench/src/bench/EngineTickBenchmark.java <<'EOF'
package bench;

import java.util.List;
import java.util.concurrent.TimeUnit;
import org.openjdk.jmh.annotations.*;
import org.wpilib.math.geometry.Pose3d;
import org.wpilib.math.geometry.Rotation3d;
import org.wpilib.math.geometry.Translation3d;
import yaece.perception.GamePieceObservation6DoF;
import yaece.season.MatchPeriod;
import yaece.season.SeasonConfig;
import yaece.tactics.RobotInventoryState;
import yaece.tactics.TacticalRecommendation;
import yaece.tactics.YaeceEngine;

@State(Scope.Thread)
@BenchmarkMode(Mode.SampleTime)
@OutputTimeUnit(TimeUnit.MICROSECONDS)
public class EngineTickBenchmark {
  private final Pose3d ego = new Pose3d(new Translation3d(4.27, 0.035, 0.0), new Rotation3d());
  private final Pose3d piece = new Pose3d(new Translation3d(2.27, 1.8, 0.12), new Rotation3d());
  private final RobotInventoryState inventory = RobotInventoryState.empty();
  private YaeceEngine engine;
  private double now = 10.0;

  @Setup
  public void setUp() {
    engine =
        YaeceEngine.builder(
                SeasonConfig.fromClasspathResource("/yaece/seasons/sample_2027_template.json"))
            .build();
  }

  @Benchmark
  public TacticalRecommendation tick() {
    now += 0.02;
    engine.updateEgoPose(ego, now);
    engine.feedGamePieces(List.of(GamePieceObservation6DoF.field6DoF(1, piece, 0.95, now)));
    return engine.updateAndEvaluate(now, inventory, MatchPeriod.TELEOP, 120.0);
  }
}
EOF
javac --release 25 -cp "build/bench/lib/*" -processorpath "build/bench/lib/*" \
  -d build/bench/classes build/bench/src/bench/EngineTickBenchmark.java
```

Copy and run (stop the robot program first so it does not compete for CPU):

```sh
scp -r build/bench <user>@<systemcore-address>:/tmp/yaece-bench
ssh <user>@<systemcore-address>
cd /tmp/yaece-bench
java -cp "classes:lib/*" org.openjdk.jmh.Main EngineTickBenchmark \
  -f 2 -wi 5 -w 2s -i 10 -r 2s -prof gc \
  -jvmArgs "-Xms256m -Xmx256m -XX:+UseCompactObjectHeaders" \
  -rf json -rff jmh-compact.json
```

Repeat without `-XX:+UseCompactObjectHeaders` and `-rff jmh-baseline.json`.

**Check it:** read `gc.alloc.rate.norm` (bytes per tick, including the observation this benchmark
builds) and the `p0.99` sample time. This scene is smaller than the CI harness scene, so do not
compare the two byte counts directly.

## 4. async-profiler 4.6

Install the Linux ARM64 build on SystemCore. Download on the laptop, because SystemCore normally has
no internet access:

```sh
curl -fLO https://github.com/async-profiler/async-profiler/releases/download/v4.6/async-profiler-4.6-linux-arm64.tar.gz
scp async-profiler-4.6-linux-arm64.tar.gz <user>@<systemcore-address>:/tmp/
ssh <user>@<systemcore-address> 'tar -C /tmp -xzf /tmp/async-profiler-4.6-linux-arm64.tar.gz'
```

Attach to the running robot program:

```sh
cd /tmp/async-profiler-4.6-linux-arm64
./bin/asprof --version
./bin/asprof -d 60 -e cpu -f /tmp/cpu.html <pid>
./bin/asprof -d 60 -e alloc --alloc 64k -f /tmp/alloc.html <pid>
./bin/asprof -d 60 -e wall -t -i 5ms -f /tmp/wall.html <pid>
```

If `-e cpu` reports that perf events are unavailable, use `-e ctimer`. Do not loosen kernel security
settings on a competition robot.

Profile from JVM start, to include class loading and JIT warmup:

```text
-agentpath:/tmp/async-profiler-4.6-linux-arm64/lib/libasyncProfiler.so=start,event=alloc,alloc=64k,file=/tmp/alloc-start.html
```

Use it inside JMH (from `/tmp/yaece-bench`):

```sh
java -cp "classes:lib/*" org.openjdk.jmh.Main EngineTickBenchmark -f 1 \
  -prof "async:libPath=/tmp/async-profiler-4.6-linux-arm64/lib/libasyncProfiler.so;event=alloc;output=flamegraph;dir=/tmp/yaece-flame"
```

**Check it:** open the HTML flame graph and confirm it contains `yaece.tactics.YaeceEngine` frames.

## Record with every result

- SystemCore image version and `java -version`
- YAECE commit and the full JVM argument list
- Whether the robot program, cameras and coprocessors were running
- Bytes per tick, p99 tick time, and GC pause count and maximum
