<?php
// Cinedor API settings. Change this file on your hosting (File Manager → Edit).

return [
    // API keys. Leave the list empty and the API is open (no key needed).
    //   plan: "trial" | "monthly" | "lifetime"
    //   expires: last day, "YYYY-MM-DD" (lifetime needs none)
    //   paused: true stops the key at once without deleting it
    // Make a new key in the browser: <your-site>/key/new?plan=monthly&name=Rahim&admin=<admin_password below>
    'keys' => [
        // ['key' => 'cd_live_xxxxxxxx', 'name' => 'Cinedor app', 'plan' => 'lifetime', 'expires' => '', 'paused' => false],
        // ['key' => 'cd_live_yyyyyyyy', 'name' => 'Rahim', 'plan' => 'monthly', 'expires' => '2027-01-12', 'paused' => false],
    ],

    // Password for /key/new (making keys from the browser). Empty = that page is off.
    'admin_password' => '',

    // Seconds the same answer is reused before MovieBox is asked again (stream links are never reused).
    'cache_seconds' => 60,
];
