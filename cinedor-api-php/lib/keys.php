<?php
// Checks the API key sent with a request (x-api-key header, ?apiKey= or ?api_key=).

function cd_sent_key(): string {
    $h = $_SERVER['HTTP_X_API_KEY'] ?? ($_SERVER['REDIRECT_HTTP_X_API_KEY'] ?? '');
    if ($h === '' && function_exists('getallheaders')) {
        foreach (getallheaders() as $k => $v) if (strtolower($k) === 'x-api-key') $h = $v;
    }
    if ($h === '') $h = $_GET['apiKey'] ?? ($_GET['api_key'] ?? '');
    return trim((string)$h);
}

/** ['ok'=>bool, 'status'=>int, 'error'=>string, 'info'=>array] */
function cd_check_key(array $keys, string $sent, ?int $now = null): array {
    $now = $now ?? time();
    $keys = array_values(array_filter($keys, fn($k) => is_array($k) && trim((string)($k['key'] ?? '')) !== ''));
    if (!$keys) return ['ok' => true, 'status' => 200, 'info' => ['plan' => 'open']];
    if ($sent === '') return ['ok' => false, 'status' => 401, 'error' => 'API key missing. Send it in the x-api-key header or ?apiKey=.'];
    $found = null;
    foreach ($keys as $k) if (hash_equals(trim((string)$k['key']), $sent)) { $found = $k; break; }
    if (!$found) return ['ok' => false, 'status' => 403, 'error' => 'This API key is not valid.'];
    if (!empty($found['paused'])) return ['ok' => false, 'status' => 403, 'error' => 'This API key is paused.'];
    $plan = strtolower((string)($found['plan'] ?? 'monthly'));
    $expires = (string)($found['expires'] ?? '');
    $left = null;
    if ($plan !== 'lifetime' && $expires !== '') {
        $end = strtotime(strlen($expires) === 10 ? $expires . ' 23:59:59 UTC' : $expires);
        if ($end !== false) $left = (int)ceil(($end - $now) / 86400);
    }
    if ($left !== null && $left < 0) return ['ok' => false, 'status' => 403, 'error' => 'This API key has expired.'];
    return ['ok' => true, 'status' => 200, 'info' => [
        'name' => (string)($found['name'] ?? ''), 'plan' => $plan,
        'expires' => $plan === 'lifetime' ? '' : $expires, 'daysLeft' => $left,
    ]];
}

function cd_new_key(string $plan, string $name): array {
    $days = ['trial' => 3, 'monthly' => 30][$plan] ?? null;
    $key = 'cd_live_' . rtrim(strtr(base64_encode(random_bytes(18)), '+/', '-_'), '=');
    return ['key' => $key, 'name' => $name, 'plan' => $plan,
        'expires' => $days ? gmdate('Y-m-d', time() + $days * 86400) : '', 'paused' => false];
}
