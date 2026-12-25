# Text and variables

A section's text is any words, plus variables in braces. In the text field, variables are blue and [style tags](https://github.com/MikeLBN/typeclock/wiki/Styles) are pink.

- **Variables** lists them all with their current values, plus ready-made examples.
- **Symbols** shows every character the section's font has, grouped by Unicode block, with search. Icon fonts' private-use characters get their own tab.
- **Format codes** shows the codes for time and date.

A section whose variables are all empty hides itself, so `Alarm {alarm}` disappears when no alarm is set. A new line starts a new line in the widget. `{{` and `}}` show a brace.

None of these need a permission.

| Variable | Shows |
|---|---|
| `{time:HH:mm}` | The time, in any format |
| `{date:EEEE, d MMMM}` | The date, in any format |
| `{alarm:EEE HH:mm}` | Your next alarm; empty when none is set |
| `{alarm-in}` | Time left until your next alarm, like 7 h 20 min |
| `{battery}` | Battery level, like 87 |
| `{charging}` | Charging or Full while plugged in |
| `{plugged}` | USB, Charger, Wireless or Dock |
| `{charge-time}` | Time left until full while charging |
| `{battery-temp}` | Battery temperature in °C |
| `{network}` | Wi-Fi, Mobile data, Ethernet, VPN or Offline |
| `{ringer}` | Ring, Vibrate or Silent |
| `{dnd}` | Do Not Disturb while it's on |
| `{volume}` | Media volume, like 60 |
| `{device}` | The phone's name |
| `{model}` | The phone model |
| `{android}` | Android version |
| `{uptime}` | Time since the phone started |
| `{storage-free}`, `{storage-total}` | Storage |
| `{memory-free}` | Free memory |

## Format codes

For `{time:…}`, `{date:…}` and `{alarm:…}`:

| Code | Shows |
|---|---|
| `HH` / `H` | Hour 00–23 / 0–23 |
| `hh` / `h` | Hour 01–12 / 1–12 |
| `mm` | Minutes |
| `a` | AM / PM |
| `EEEE` / `EEE` / `EEEEE` | Wednesday / Wed / W |
| `d` / `dd` | Day of the month |
| `D` | Day of the year |
| `MMMM` | Month name inside a date (Polish "grudnia") |
| `LLLL` | Month name on its own (Polish "grudzień") |
| `MMM` / `MM` | Dec / 12 |
| `yyyy` / `yy` | 2026 / 26 |
| `w` | Week of the year |
| `Q` | Quarter |

Day and month names follow the phone's language. Seconds work, but the widget redraws once a minute.
