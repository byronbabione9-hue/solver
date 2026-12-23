# Arrow Game Solver source

This is a reconstructed Android Studio project for the offline arrow solver. The Java Android layer was recovered from the v0.22 APK with JADX because the original Gradle source was not present in the workspace. The source includes manual cleanup of the recovered record class and a fix for the game-package restriction that prevented it from starting in other apps.

## Build

Open this folder in Android Studio, install Android SDK Platform 35 and JDK 17, sync Gradle, then choose **Build > Build APK(s)**. The debug APK is written to `app/build/outputs/apk/debug/app-debug.apk`.

## What changed

- The accessibility service now accepts any foreground app instead of requiring one hard-coded game package.
- The offline image reader estimates local board background colors and scans a wider vertical area.
- The reader proceeds when it recognizes arrowheads, even when the app is not Color Flow. On boards with the **#** control, it ignores the pale guide grid and checks whether each arrowhead has a clear straight exit ray; an arrow may bend or cross its own body without blocking that exit.
- Maze Go's dim, outlined arrows are recognized from the full board, and the lower-right grid control is located from its grid icon. **Solve** can mark a safe exit that reaches the board edge even if the arrow's ray continues into the surrounding margin.
- Autoplay recognizes and taps Easy Go Arrow's blue **Next Level** button and the purple **Next Level** button used by Maze Go, then continues solving up to the configured level limit (999 by default). Set the limit with **Levels** and start autoplay with **Start**.
- When several arrows have clear, independent exits, autoplay taps up to five rapidly in sequence and then rescans the board.
- Autoplay waits until it recognizes the opened level board, then waits four seconds and makes exactly two inward pinches to zoom out and reveal the board before solving. If no clear arrow is found, it taps the game's **#** grid toggle once per level and scans again.
- No zoom or drag gestures run while solving a level; the only pinch gesture is inward during the level-start pause. When no move is detected, autoplay rescans without dragging the screen.
- It keeps the old Color Flow completion button and ruler handling. Other games can have different level-completion screens and may need a manual tap.

The arrowhead detector still expects clear visual contrast and a straight exit direction. This source does not promise compatibility with every arrow game or special board mechanic. Test each game before relying on autoplay.

## Recovered-source note

The Java files are decompiled and cleaned up, not the authoring originals. This project has not been built or emulator-tested in this workspace.
