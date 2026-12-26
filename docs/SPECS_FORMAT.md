# Phone spec data format (shared by the app and the website)

One JSON file per phone, `specs/<codename>.json`, plus `specs/index.json` listing codenames.
Facts only, written in our own words and layout. Sources: makers' own product pages and openly
licensed datasets. Never copy pages or text from GSMArena or other spec sites.

```json
{
  "codename": "rothko",
  "name": "Xiaomi 14T Pro",
  "brand": "Xiaomi",
  "announced": "2024-09-26",
  "sources": ["https://www.mi.com/global/product/xiaomi-14t-pro/specs/"],
  "groups": {
    "Network":   {"Technology": "GSM / HSPA / LTE / 5G"},
    "Body":      {"Size": "160.4 x 75.1 x 8.39 mm", "Weight": "209 g"},
    "Display":   {"Type": "AMOLED, 144Hz", "Size": "6.67 in", "Resolution": "1220 x 2712"},
    "Platform":  {"Chipset": "Dimensity 9300+", "OS at launch": "Android 14, HyperOS 1"},
    "Memory":    {"RAM / storage": "12/256, 12/512, 12/1024 GB"},
    "Camera":    {"Main": "50 MP", "Telephoto": "50 MP 2.6x", "Ultrawide": "12 MP", "Front": "32 MP"},
    "Battery":   {"Capacity": "5000 mAh", "Charging": "120W wired, 50W wireless"}
  },
  "support": {"eol": "2029-09-26", "aer": true, "os_upgrades": 4, "security_years": 5},
  "scores": {"benchmark": null, "benchmark_source": null}
}
```

Rules
- `support.eol` comes from the tracker the app already uses; `aer` from Xiaomi's AER page.
- `scores` stay empty until a source whose terms allow reuse is found; rankings show only real data.
