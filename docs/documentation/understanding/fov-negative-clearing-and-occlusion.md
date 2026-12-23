---
description: Why an empty picture is useful, and when it is not.
icon: eye-slash
---

# Ghosts and hidden pieces

A robot has to remember pieces, because it cannot look everywhere at once. But what it remembers gets old. A piece that another robot took is a **ghost**: it exists only in memory.

## Why a timer is not enough

The simple solution is to forget each piece after some time. No single time works well:

* **Short, like 0.5 s**: The robot forgets real pieces as soon as it turns away.
* **Long, like 5 s**: The robot drives to pieces that are gone.

YAECE has a timer too, set to 1.8 s. But most ghosts are deleted earlier, in another way.

## An empty picture is information

If a camera looks at a place and sees no piece, then there is no piece. YAECE uses this for each camera frame. It goes through all remembered pieces and asks:

1. Is the piece between the nearest and the farthest distance of the camera?
2. Is it inside the view, and not in the outer 4 degrees?
3. Is no robot in the way?
4. Did the camera still not report it?

If the answer is yes four times, the piece was missed once. After two misses it is deleted.

<figure><img src="../.gitbook/assets/yaece-ghost-clearing.svg" alt="Top view of a camera. Ball 1 is in clear view but missing in 2 frames, so it is deleted. Ball 2 is behind a robot, so it is kept. Ball 3 is in the outer 4 degrees of the view, so it is kept."><figcaption><p>Only the first ball is deleted.</p></figcaption></figure>

## Why it waits for two misses

Cameras miss real pieces now and then, for example because of motion blur. If a camera misses 5% of the time, two misses in a row are rare. The second frame costs only a few hundredths of a second.

## Why the edges do not count

At the edge of the picture, a piece may be cut in half, and the lens bends straight lines. Cameras miss more there. So YAECE does not trust an empty edge.

## Why robots cast a shadow

A piece behind a robot is hidden. YAECE draws a line from the camera to the piece. If the line passes a robot closer than its radius plus 0.10 m, the frame does not count for this piece.

This works only for robots that YAECE knows about. It does not know about walls and towers. That is why the farthest distance of a camera should be a distance at which it really finds every piece.

To set this up, read [How do I clear ghost game pieces?](../how-to/clear-ghost-game-pieces-fov.md)
