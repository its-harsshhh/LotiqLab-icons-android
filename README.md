# com.lotiqlab:icons

[LotiqLab animated icons](https://lotiqlab.com/animated-icons) for Jetpack Compose: 1,161 icons that move.
- Outline, solid or duotone, at any weight, in any color.
- Built in: no Lottie runtime.
- Needs minSdk 24.

## Install

1. **Add the library** to `app/build.gradle.kts`:

   ```kotlin
   implementation("com.lotiqlab:icons:1.0.0")
   ```

2. **Add the icons you use.** In your project folder, run:

   ```bash
   npx lotiqlab add bell check
   ```

   That writes `app/src/main/assets/lotiqlab/bell.lqi` and `check.lqi`.

## Use

```kotlin
import com.lotiqlab.icons.LotiqLabIcon

LotiqLabIcon(name = "bell", modifier = Modifier.size(24.dp))           // plays on tap and hover

LotiqLabIcon(
    name = "bell",
    style = LotiqLabIconStyle.Duotone,
    weight = 1.5f,
    color = Color(0xFFF97316),
    motion = LotiqLabMotion.Strong,
)

var done by remember { mutableStateOf(false) }
LotiqLabIcon(name = "check", on = done, modifier = Modifier.clickable { done = !done })
```

| Parameter | Default | |
|---|---|---|
| `style` | `Outline` | `Outline`, `Solid` or `Duotone`. |
| `weight` | `2f` | Outline weight, from 1 to 3. |
| `color` | black | Any `Color`. |
| `motion` | `Light` | `Light` is short and quiet. `Strong` is bigger. |
| `trigger` | `Auto` | Two-state icons follow `on` (or switch on tap), loaders loop, and every other icon plays on tap and hover. You can also set `Hover`, `Tap`, `Loop`, `Once` or `None`. |
| `on` | | Two-state icons only. `true` shows the end state. |
| `contentDescription` | the icon's name | The TalkBack label. |
| `state` | | `rememberLotiqLabIconState()`, then call `state.play()` from your code. |

- **Taps:** the icon never consumes a tap, so a `clickable` around it still works.
- **Removed animations:** when the system setting is on, icons don't play on their own.

## License

MIT. See `LICENSE`. The `.lqi` format is in `FORMAT.md`.
