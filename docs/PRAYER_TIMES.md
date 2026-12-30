# Prayer times and Qibla · review build

Tools → Prayer times and Qibla shows city-centre estimates for 13 Pakistan presets. Select a city and Asr rule. The default is Lahore with Hanafi Asr. Navigation covers the previous and next 366 days. Today follows the PKT date and the screen refreshes at minute boundaries while visible. Device location, sensor access, network lookups and alarms are unnecessary.

## How to read the estimates

- Times use PKT (UTC+05:00) regardless of the phone time zone. The Karachi method uses 18° twilight at both ends of the day. Sunrise and sunset use a flat horizon and a solar centre 0.833° below it. No terrain, altitude or local congregation adjustment is applied.
- Dhuhr follows solar noon. The Asr rule adds either one or two object heights to the noon shadow. The app shows the next whole minute after each estimated start and rounds sunrise down. Sunrise marks the end of the Fajr window and is excluded from the next-prayer indicator. Check local schedules for observance.
- Qibla is the initial great-circle bearing to 21.4225° N, 39.8262° E clockwise from true north. The diagram stays north-up even in right-to-left layouts. It does not track phone orientation. The existing magnetic compass cannot be used as true north without correction.

## Sources and verification

- [US Naval Observatory solar coordinates](https://aa.usno.navy.mil/faq/sun_approx) and [NOAA solar geometry](https://gml.noaa.gov/grad/solcalc/solareqns.PDF). Each event is refined three times using its estimated instant.
- [Prayer conventions](https://praytimes.org/docs/methods) and [Asr calculation](https://praytimes.org/docs/calculation).
- City centres from [GeoNames, Pakistan](https://www.geonames.org/PK/largest-cities-in-pakistan.html) and [Islamabad](https://www.geonames.org/1176615), rounded to 0.001°, [CC BY](https://www.geonames.org/export/).
- The test fixtures compare selected 2026 events with [Lahore on 30 December](https://www.timeanddate.com/sun/pakistan/lahore?month=12&year=2026), [Lahore prayer times](https://www.halaltrip.com/prayer-tools/prayer-times/pakistan/lahore), [Karachi on 21 June](https://www.timeanddate.com/sun/pakistan/karachi?month=6&year=2026) and [Islamabad on 1 March](https://www.timeanddate.com/sun/pakistan/islamabad?month=3&year=2026). The two-minute tolerance applies to these controls only. The [Lahore bearing](https://zekaland.com.tr/kuranhocam/en/qibla/lahore) and a forward great-circle calculation check direction.
- On-device review still needed. Change the phone time zone without changing the instant, test PKT midnight and resuming after midnight, check the next-day Fajr label after Isha, compare the two Asr modes and verify that the arrow remains westward in Urdu. No signing or installation is required for the unit suite.
