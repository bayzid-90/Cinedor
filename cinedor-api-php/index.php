<?php
// Cinedor API (PHP). Upload this whole folder to your hosting; nothing to install.
//   /                 status page
//   /api/v1/...       Server 1 (MovieBox), the same answers as the Cloudflare worker
//   /api/status       one status check (?check=s1-search …)
//   /key              shows the plan of the key you send
//   /key/new          makes a new key (needs admin_password from config.php)

declare(strict_types=1);
error_reporting(E_ALL & ~E_DEPRECATED & ~E_NOTICE);
ini_set('display_errors', '0');
@set_time_limit(40);

require __DIR__ . '/lib/cache.php';
require __DIR__ . '/lib/keys.php';
require __DIR__ . '/lib/server1.php';
require __DIR__ . '/lib/status.php';

$CONFIG = (is_file(__DIR__ . '/config.php') ? require __DIR__ . '/config.php' : []) + [
    'keys' => [], 'admin_password' => '', 'cache_seconds' => 60,
];

function cd_send($body, int $status = 200, bool $cacheable = false): void {
    http_response_code($status);
    header('Content-Type: application/json; charset=utf-8');
    header('Access-Control-Allow-Origin: *');
    header('Access-Control-Allow-Headers: x-api-key, content-type');
    header('Access-Control-Allow-Methods: GET, OPTIONS');
    header('Cache-Control: ' . ($cacheable ? 'public, max-age=60' : 'no-store'));
    echo is_string($body) ? $body : json_encode($body, JSON_UNESCAPED_SLASHES | JSON_UNESCAPED_UNICODE);
    exit;
}

// Which address was asked for, wherever the folder sits (site root or a sub-folder).
$base = rtrim(str_replace('\\', '/', dirname($_SERVER['SCRIPT_NAME'] ?? '/')), '/');
$path = parse_url($_SERVER['REQUEST_URI'] ?? '/', PHP_URL_PATH) ?: '/';
if ($base !== '' && strpos($path, $base) === 0) $path = substr($path, strlen($base));
if ($path === '/index.php') $path = '/';
if (isset($_GET['route'])) $path = '/' . ltrim((string)$_GET['route'], '/'); // servers without .htaccess
$path = '/' . trim($path, '/');

if (($_SERVER['REQUEST_METHOD'] ?? 'GET') === 'OPTIONS') cd_send('', 204);

// ----- status page and checks (no key needed) -----
if ($path === '/') {
    header('Content-Type: text/html; charset=utf-8');
    readfile(__DIR__ . '/status.html');
    exit;
}
if ($path === '/api/status') {
    cd_send(cd_run_check((string)($_GET['check'] ?? '')));
}

// ----- making a key from the browser -----
if ($path === '/key/new') {
    $pw = (string)$CONFIG['admin_password'];
    if ($pw === '' || !hash_equals($pw, (string)($_GET['admin'] ?? ''))) cd_send(['ok' => false, 'error' => 'Not allowed'], 403);
    $plan = strtolower((string)($_GET['plan'] ?? 'monthly'));
    if (!in_array($plan, ['trial', 'monthly', 'lifetime'], true)) cd_send(['ok' => false, 'error' => 'plan: trial, monthly or lifetime'], 400);
    $k = cd_new_key($plan, (string)($_GET['name'] ?? ''));
    $line = sprintf("['key' => '%s', 'name' => %s, 'plan' => '%s', 'expires' => '%s', 'paused' => false],",
        $k['key'], var_export($k['name'], true), $k['plan'], $k['expires']);
    cd_send(['ok' => true, 'copy_this_line_into_config_php' => $line, 'key' => $k]);
}

// ----- everything below needs a valid key (when keys are set) -----
$key = cd_check_key((array)$CONFIG['keys'], cd_sent_key());
if (!$key['ok']) cd_send(['ok' => false, 'error' => $key['error']], $key['status']);
if ($path === '/key') cd_send(['ok' => true] + $key['info']);

if (strpos($path, '/api/v1/') === 0) {
    $params = $_GET;
    unset($params['apiKey'], $params['api_key'], $params['route']);
    $cacheable = !preg_match('#/(stream|status|health|diag)$#', $path);
    ksort($params);
    $ck = 's1:' . $path . '?' . http_build_query($params);
    $ttl = (int)$CONFIG['cache_seconds'];
    if ($cacheable && $ttl > 0 && ($hit = cd_cache_get($ck, $ttl)) !== null) cd_send($hit, 200, true);
    try {
        $out = cd_handle_s1($path, $params);
    } catch (Throwable $e) {
        cd_send(['error' => $e->getMessage() ?: 'Upstream error'], 502);
    }
    if ($out === null) cd_send(['error' => 'Not found'], 404);
    if (is_array($out) && ($out['code'] ?? 0) === 404) cd_send($out, 404);
    $json = json_encode($out, JSON_UNESCAPED_SLASHES | JSON_UNESCAPED_UNICODE);
    if ($cacheable && $ttl > 0) cd_cache_put($ck, $json);
    cd_send($json, 200, $cacheable);
}

cd_send(['error' => 'Not found'], 404);
