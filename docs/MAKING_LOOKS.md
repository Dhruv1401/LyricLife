# Make a look

A look is one small text file: layout, typeface, motion, light, background and colours. You can make
one without writing code.

1. Play a song, open the controls and shape the look under **Tune**.
2. Save it, open its menu under **Looks** and choose **Save as file**.
3. Add the file to `app/src/main/assets/looks/` in a pull request, or paste it into a
   ["Share a look" issue](../../../issues/new?template=look.yml) and someone will add it for you.

It ships in the next release, with your name on it.

```json
{
  "lyricmotion_look": 1,
  "name": "Deep Water",
  "author": "your name",
  "mode": "drift",
  "font": "instrument",
  "backdrop": "ink",
  "customColors": true,
  "colors": "#1F6FEB #0B3C6F #7FE7DC",
  "motion": 0.55
}
```

Leave out anything you do not want to change. Every key, its range and its default are in the table
below; `tools/test.sh` checks the file and names the line that is wrong.

| Key | Values |
|---|---|
| `mode` | `auto` `sing` `poster` `impact` `cinema` `solo` `drift` `scatter` `depth` `stairs` `wave` `spine` `vine` `message` |
| `chorus` | another layout for lines that come back: `impact` `poster` `solo` `stairs` `wave` `spine` `cinema` `depth` `scatter`. Works with every layout that sets one line at a time |
| `follow` | dials the song may move, as `dial:signal`, for example `"glow:beat dim:chorus"`. Dials: `glow` `intensity` `flow` `dim` `vignette` `grain`. Signals: `beat` `word` `voice` (held notes) `chorus` `song` |
| `entrance` | `auto` `rise` `slam` `slice` `whip` `glitch` `echo` |
| `font` | `auto` `anton` `archivo` `rozha` `dmserif` `instrument` `khand` `inter` |
| `textCase` | `auto` `asis` `upper` `lower` |
| `backdrop` | `auto` `liquid` `mesh` `glass` `lines` `light` `plasma` `ink` `satin` `art` `flat` |
| `colors` | three hex colours, used when `customColors` is `true` |
| `typeScale` | 0.6 to 1.6 (1) |
| `spacing` | 0.6 to 2 (1) |
| `motion` `sing` `beat` `camera` | 0 to 1.6 (1) |
| `spread` | 0.5 to 1.6 (1) |
| `tilt` `glow` `flow` | 0 to 2 (1) |
| `grain` `vignette` | 0 to 1 (0.5) |
| `intensity` | 0.3 to 1.6 (1) |
| `dim` | 0 to 0.8 (0) |
| `acts` | `true` or `false`: words act out what they mean now and then |
| `fx` `links` `cover` `vinyl` `caption` | `true` or `false` |

A good look has one strong idea. If everything is turned up, nothing stands out.
