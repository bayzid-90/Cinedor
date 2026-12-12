<?php
// Cinedor Server 1 in PHP: the /api/v1/* answers the Cinedor app uses, taken from MovieBox.
// Same endpoints as the Cloudflare worker, so the app needs no change.

const CD_HOSTS = ['https://h5-api.aoneroom.com', 'https://moviebox01.com', 'https://movie-box.co', 'https://themoviebox.xyz'];
const CD_SPORTS_HOST = 'https://h5-sport-api.aoneroom.com';
const CD_API = '/wefeed-h5api-bff';
const CD_UA = 'Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36';
const CD_REFERER = 'https://movie-box.co/';
const CD_VERSION = '2.0.0-php';

const CD_PLATFORMS = [
    'netflix' => 'Netflix', 'prime' => 'PrimeVideo', 'primevideo' => 'PrimeVideo', 'disney' => 'Disney',
    'apple' => 'AppleTV', 'appletv' => 'AppleTV', 'viu' => 'Viu', 'hulu' => 'Hulu', 'zee5' => 'Zee5',
    'vivamax' => 'Vivamax', 'hoichoi' => 'Hoichoi', 'showmax' => 'Showmax',
];
const CD_GENRES = ['Action', 'Adventure', 'Animation', 'Comedy', 'Crime', 'Documentary', 'Drama', 'Family',
    'Fantasy', 'History', 'Horror', 'Music', 'Mystery', 'Romance', 'Sci-Fi', 'Sport', 'Thriller', 'War', 'Western'];

class CdUpstreamError extends Exception {}

// ---------- session (token + the host that answered last), kept in cache/ ----------

function cd_state(): array {
    if (!isset($GLOBALS['__cd_state'])) {
        $raw = cd_cache_get('mb-state', 6 * 3600);
        $s = $raw ? (json_decode($raw, true) ?: []) : [];
        $GLOBALS['__cd_state'] = $s + ['bearer' => '', 'host' => 0];
    }
    return $GLOBALS['__cd_state'];
}
function cd_state_set(array $changes): void {
    $s = array_merge(cd_state(), $changes);
    if ($s === $GLOBALS['__cd_state']) return;
    $GLOBALS['__cd_state'] = $s;
    cd_cache_put('mb-state', json_encode($s));
}
function cd_bearer(): string { return (string)cd_state()['bearer']; }
function cd_pref_host(): int { return (int)cd_state()['host']; }

function cd_client_token(): string {
    $ts = (string)time();
    return $ts . ',' . md5(strrev($ts));
}

function cd_clean_path(?string $p): string {
    $p = ltrim(trim((string)$p), '/');
    return $p === '' ? 'movie' : $p;
}
function cd_detail_referer(?string $id, ?string $path): string {
    return $id ? 'https://movie-box.co/movies/' . cd_clean_path($path) . '?id=' . $id : CD_REFERER;
}

function cd_headers(string $lang, string $referer, bool $withBearer): array {
    $u = parse_url($referer);
    $h = [
        'User-Agent: ' . CD_UA,
        'Accept: application/json',
        'Referer: ' . $referer,
        'Origin: ' . $u['scheme'] . '://' . $u['host'],
        'X-Client-Info: {"timezone":"Asia/Dhaka"}',
        'X-Vip-Restrict: 0',
        'X-No-High-Risk-Restrict: 1',
        'X-Request-Lang: ' . ($lang ?: 'en'),
    ];
    $b = cd_bearer();
    if ($withBearer && $b !== '') $h[] = 'Authorization: Bearer ' . $b;
    else $h[] = 'X-Client-Token: ' . cd_client_token();
    return $h;
}

/** A curl handle for one MovieBox call; response headers are collected into $hdrs. */
function cd_handle(string $url, array $headers, ?array $body, array &$hdrs, int $timeout = 8) {
    $ch = curl_init($url);
    $hdrs = [];
    curl_setopt_array($ch, [
        CURLOPT_RETURNTRANSFER => true,
        CURLOPT_ENCODING => '',
        CURLOPT_CONNECTTIMEOUT => 5,
        CURLOPT_TIMEOUT => $timeout,
        CURLOPT_FOLLOWLOCATION => true,
        CURLOPT_HEADERFUNCTION => function ($c, $line) use (&$hdrs) {
            $p = strpos($line, ':');
            if ($p !== false) $hdrs[] = [strtolower(trim(substr($line, 0, $p))), trim(substr($line, $p + 1))];
            return strlen($line);
        },
    ]);
    if ($body !== null) {
        $headers[] = 'Content-Type: application/json';
        curl_setopt($ch, CURLOPT_POST, true);
        curl_setopt($ch, CURLOPT_POSTFIELDS, json_encode($body, JSON_UNESCAPED_UNICODE));
    }
    curl_setopt($ch, CURLOPT_HTTPHEADER, $headers);
    return $ch;
}

function cd_capture_token(array $hdrs): void {
    foreach ($hdrs as [$k, $v]) {
        if ($k === 'x-user') {
            $j = json_decode($v, true);
            if (!empty($j['token'])) { cd_state_set(['bearer' => $j['token']]); return; }
        }
    }
    foreach ($hdrs as [$k, $v]) {
        if ($k === 'set-cookie' && preg_match('/(?:^|[;,]\s*)token=([^;]+)/', $v, $m) && $m[1] !== '') {
            cd_state_set(['bearer' => $m[1]]);
            return;
        }
    }
}

function cd_bootstrap_bearer(string $lang): void {
    $n = count(CD_HOSTS);
    for ($i = 0; $i < $n; $i++) {
        $host = CD_HOSTS[(cd_pref_host() + $i) % $n];
        $hdrs = [];
        $ch = cd_handle($host . CD_API . '/subject/everyone-search', cd_headers($lang, CD_REFERER, false), null, $hdrs, 6);
        curl_exec($ch);
        curl_close($ch);
        cd_capture_token($hdrs);
        if (cd_bearer() !== '') return;
    }
}

function cd_url(string $host, string $path, array $query): string {
    $q = [];
    foreach ($query as $k => $v) if ($v !== null && $v !== '') $q[$k] = (string)$v;
    return $host . CD_API . $path . ($q ? '?' . http_build_query($q) : '');
}

/** Reads one answer: the decoded object, or an error text. */
function cd_read($status, $text, string $host, &$err) {
    if ($status < 200 || $status >= 300 || $text === '' || $text === false) {
        $err = $host . ' HTTP ' . $status . ($status == 429 ? ' (rate-limited)' : '');
        return null;
    }
    $data = json_decode($text, false, 512, JSON_BIGINT_AS_STRING);
    if (is_object($data) && ((isset($data->code) && $data->code === 0) || property_exists($data, 'data'))) return $data;
    $err = $host . ' unexpected payload';
    return null;
}

/** Calls MovieBox, trying every host until one answers. Returns the decoded answer (objects). */
function mb(string $path, array $o = []) {
    $o += ['query' => [], 'body' => null, 'lang' => 'en', 'referer' => CD_REFERER, 'sports' => false, 'needBearer' => false];
    if ($o['needBearer'] && cd_bearer() === '') cd_bootstrap_bearer($o['lang']);
    $n = count(CD_HOSTS);
    $hosts = $o['sports'] ? [CD_SPORTS_HOST] : array_map(fn($i) => CD_HOSTS[(cd_pref_host() + $i) % $n], range(0, $n - 1));
    $errs = [];
    $refreshed = false;
    foreach ($hosts as $host) {
        for ($attempt = 0; $attempt < 2; $attempt++) {
            $hdrs = [];
            $ch = cd_handle(cd_url($host, $path, $o['query']), cd_headers($o['lang'], $o['referer'], !$o['sports']), $o['body'], $hdrs);
            $text = curl_exec($ch);
            $status = curl_getinfo($ch, CURLINFO_RESPONSE_CODE);
            $cerr = curl_error($ch);
            curl_close($ch);
            if ($text === false) { $errs[] = $host . ' ' . $cerr; break; }
            cd_capture_token($hdrs);
            if (!$o['sports'] && !$refreshed && ($status == 400 || $status == 401) && stripos($text, 'invalid token') !== false) {
                $refreshed = true;
                cd_state_set(['bearer' => '']);
                cd_bootstrap_bearer($o['lang']);
                continue;
            }
            $err = '';
            $data = cd_read($status, $text, $host, $err);
            if ($data !== null) {
                if (!$o['sports']) cd_state_set(['host' => array_search($host, CD_HOSTS)]);
                return $data;
            }
            $errs[] = $err;
            break;
        }
    }
    throw new CdUpstreamError('MovieBox unavailable: ' . implode(' | ', $errs));
}

/** Several MovieBox calls at once (first try in parallel; any that fail are retried one by one). */
function mb_all(array $calls): array {
    $mh = curl_multi_init();
    $handles = [];
    $hdrs = [];
    $host = CD_HOSTS[cd_pref_host() % count(CD_HOSTS)];
    foreach ($calls as $i => [$path, $o]) {
        $o += ['query' => [], 'body' => null, 'lang' => 'en', 'referer' => CD_REFERER];
        $hdrs[$i] = [];
        $handles[$i] = cd_handle(cd_url($host, $path, $o['query']), cd_headers($o['lang'], $o['referer'], true), $o['body'], $hdrs[$i]);
        curl_multi_add_handle($mh, $handles[$i]);
    }
    do {
        $st = curl_multi_exec($mh, $running);
        if ($running) curl_multi_select($mh, 1.0);
    } while ($running && $st == CURLM_OK);
    $out = [];
    foreach ($handles as $i => $ch) {
        $text = curl_multi_getcontent($ch);
        $status = curl_getinfo($ch, CURLINFO_RESPONSE_CODE);
        curl_multi_remove_handle($mh, $ch);
        curl_close($ch);
        cd_capture_token($hdrs[$i]);
        $err = '';
        $data = cd_read($status, (string)$text, $host, $err);
        if ($data === null) {
            try { $data = mb($calls[$i][0], $calls[$i][1]); } catch (Throwable $e) { $data = null; }
        }
        $out[$i] = $data;
    }
    curl_multi_close($mh);
    return $out;
}

function cd_safe(callable $f) {
    try { return $f(); } catch (Throwable $e) { return null; }
}

function cd_items($resp): array {
    if (!is_object($resp) || !isset($resp->data)) return [];
    $d = $resp->data;
    if (is_array($d)) return $d;
    foreach (['items', 'subjectList', 'subjects', 'list'] as $k) if (isset($d->$k) && is_array($d->$k)) return $d->$k;
    return [];
}

/** Pings every MovieBox host directly, for diagnosis. */
function cd_diag(string $lang): array {
    $out = [];
    foreach (CD_HOSTS as $host) {
        $hdrs = [];
        $ch = cd_handle(cd_url($host, '/subject/trending', ['page' => 1, 'perPage' => 3]), cd_headers($lang, CD_REFERER, false), null, $hdrs);
        $text = curl_exec($ch);
        $status = curl_getinfo($ch, CURLINFO_RESPONSE_CODE);
        $cerr = curl_error($ch);
        curl_close($ch);
        if ($text === false) { $out[$host] = ['ok' => false, 'detail' => $cerr]; continue; }
        $detail = 'HTTP ' . $status;
        $j = json_decode($text, true);
        if (is_array($j)) {
            if (isset($j['code'])) $detail .= ' code=' . $j['code'];
            if (!empty($j['message'])) $detail .= ' ' . $j['message'];
        } else $detail .= ' (not JSON: ' . substr($text, 0, 80) . ')';
        $out[$host] = ['ok' => $status >= 200 && $status < 300, 'detail' => $detail];
    }
    return $out;
}

// ---------- endpoints ----------

function cd_search(string $q, $page, string $lang) {
    return mb('/subject/search', ['body' => ['keyword' => $q, 'page' => (int)$page ?: 1, 'perPage' => 24, 'subjectType' => 0], 'lang' => $lang, 'needBearer' => true]);
}

function cd_norm(string $t): string {
    return trim(preg_replace('/[^a-z0-9\x{0980}-\x{09FF}]+/u', ' ', mb_strtolower($t)));
}

function cd_resolve(array $p, string $lang): ?array {
    $id = (string)($p['subjectId'] ?? '');
    $path = (string)($p['detailPath'] ?? '');
    if (!ctype_digit($id)) {
        $title = (string)($p['title'] ?? '');
        if ($title === '' && $id !== '' && strpos($id, '/') === false) $title = $id;
        if ($title === '') return null;
        $hits = cd_items(cd_safe(fn() => cd_search($title, 1, $lang)));
        $hit = null;
        foreach ($hits as $h) if (cd_norm($h->title ?? '') === cd_norm($title)) { $hit = $h; break; }
        $hit = $hit ?? ($hits[0] ?? null);
        if (!$hit) return null;
        $id = (string)($hit->subjectId ?? ($hit->id ?? ''));
        $path = $hit->detailPath ?? $path;
    }
    return ['id' => $id, 'path' => cd_clean_path($path)];
}

function cd_filter_body($cat, $genre, $year, $page, string $sort = 'ForYou', string $country = ''): array {
    $map = ['tv' => 2, 'series' => 2, 'drama' => 2, 'dramas' => 2, 'anime' => 6, 'short' => 7, 'shorts' => 7];
    $b = ['channelId' => $map[strtolower((string)$cat)] ?? 1, 'page' => (int)$page ?: 1, 'perPage' => 24, 'sort' => $sort];
    if ($genre && strtolower($genre) !== 'all') $b['genre'] = ucfirst($genre);
    if ($year && strtolower($year) !== 'all') $b['year'] = $year;
    if ($country) $b['country'] = $country;
    return $b;
}

/** Answers one /api/v1/... call. Returns something to send as JSON, or null for "not found". */
function cd_handle_s1(string $path, array $p) {
    $lang = $p['lang'] ?? 'en';
    $source = strtolower($p['source'] ?? 'all');
    $page = $p['page'] ?? '1';
    $mlbdOnly = $source === 'movielinkbd';
    $empty = ['code' => 0, 'data' => ['items' => []]];

    switch ($path) {
        case '/api/v1/status':
        case '/api/v1/health':
            return ['status' => 'Operational', 'version' => CD_VERSION, 'server' => 'Cinedor Server 1'];
        case '/api/v1/diag':
            return ['code' => 0, 'data' => cd_diag($lang)];
        case '/api/v1/home':
            return $mlbdOnly ? $empty : mb('/home', ['query' => ['host' => 'movie-box.co'], 'lang' => $lang]);
        case '/api/v1/trending':
            return $mlbdOnly ? $empty : mb('/subject/trending', ['query' => ['page' => $page, 'perPage' => 28], 'lang' => $lang]);
        case '/api/v1/ranking':
            return $mlbdOnly ? $empty : mb('/ranking-list/content', ['query' => ['id' => '872031290915189720', 'page' => $page, 'perPage' => 20], 'lang' => $lang]);
        case '/api/v1/upcoming':
            return $mlbdOnly ? $empty : mb('/upcoming-subject-list', ['query' => ['page' => $page, 'perPage' => 24], 'lang' => $lang]);
        case '/api/v1/updates-24h': {
            if ($mlbdOnly) return $empty;
            $latest = cd_safe(fn() => mb('/subject/filter', ['body' => cd_filter_body('', '', '', 1, 'Latest'), 'lang' => $lang]));
            if (cd_items($latest)) return $latest;
            return mb('/subject/trending', ['query' => ['page' => 1, 'perPage' => 28], 'lang' => $lang]);
        }
        case '/api/v1/sports/matches':
            return mb('/live/match-list-v5', ['sports' => true]);
        case '/api/v1/reels': {
            [$t, $u] = mb_all([
                ['/subject/trending', ['query' => ['page' => $page, 'perPage' => 24], 'lang' => $lang]],
                ['/upcoming-subject-list', ['query' => ['page' => $page, 'perPage' => 20], 'lang' => $lang]],
            ]);
            $items = array_values(array_filter(array_merge(cd_items($t), cd_items($u)),
                fn($s) => is_object($s) && !empty($s->trailer) && !empty($s->trailer->videoAddress)));
            return ['code' => 0, 'data' => ['items' => $items]];
        }
        case '/api/v1/categories': {
            $platforms = array_values(array_unique(array_values(CD_PLATFORMS)));
            return ['code' => 0, 'data' => [
                'platforms' => array_map(fn($n) => ['name' => $n, 'path' => "platform:$n"], $platforms),
                'genres' => array_map(fn($n) => ['name' => $n, 'path' => "genre:$n"], CD_GENRES),
                'categories' => [
                    ['name' => 'Movies', 'path' => 'type:movies'], ['name' => 'TV Series', 'path' => 'type:tv'],
                    ['name' => 'Anime', 'path' => 'type:anime'], ['name' => 'Short TV', 'path' => 'type:short'],
                ],
            ]];
        }
        case '/api/v1/catalog': {
            if ($mlbdOnly) return $empty;
            $cat = $p['category'] ?? '';
            [$kind, $value] = strpos($cat, ':') !== false ? explode(':', $cat, 2) : ['genre', $cat];
            if ($kind === 'platform') {
                $name = CD_PLATFORMS[preg_replace('/[\s+]/', '', strtolower($value))] ?? $value;
                return mb('/platform/play-list', ['query' => ['page' => $page, 'perPage' => 6, 'platform' => $name], 'lang' => $lang]);
            }
            if ($kind === 'type') return mb('/subject/filter', ['body' => cd_filter_body($value, '', '', $page), 'lang' => $lang]);
            return mb('/subject/filter', ['body' => cd_filter_body('', $value, '', $page), 'lang' => $lang]);
        }
        case '/api/v1/platform': {
            $raw = preg_replace('/[\s+]/', '', strtolower($p['platform'] ?? ''));
            return mb('/platform/play-list', ['query' => ['page' => $page, 'perPage' => 6, 'platform' => CD_PLATFORMS[$raw] ?? ($p['platform'] ?? '')], 'lang' => $lang]);
        }
        case '/api/v1/filter':
            if ($mlbdOnly) return $empty;
            return mb('/subject/filter', ['body' => cd_filter_body($p['cat'] ?? '', $p['genre'] ?? '', $p['year'] ?? '', $page, 'ForYou', $p['country'] ?? ''), 'lang' => $lang]);
        case '/api/v1/filter-options':
            return mb('/filter', ['lang' => $lang]);
        case '/api/v1/search': {
            $q = trim($p['q'] ?? ($p['keyword'] ?? ''));
            if ($q === '' || $mlbdOnly) return $empty;
            return cd_search($q, $page, $lang);
        }
        case '/api/v1/suggest': {
            $q = trim($p['q'] ?? '');
            if ($q === '') return $empty;
            return mb('/subject/search-suggest', ['body' => ['keyword' => $q, 'perPage' => 10], 'lang' => $lang]);
        }
        case '/api/v1/hot-search':
            return mb('/subject/everyone-search', ['lang' => $lang]);
        case '/api/v1/details': {
            if ($mlbdOnly) return ['code' => 404, 'error' => 'Not on Server 1'];
            $s = cd_resolve($p, $lang);
            if (!$s) return ['code' => 404, 'error' => 'Title not found'];
            return mb('/detail', ['query' => ['detailPath' => $s['path'], 'subjectId' => $s['id']], 'lang' => $lang, 'referer' => cd_detail_referer($s['id'], $s['path'])]);
        }
        case '/api/v1/stream': {
            $none = ['code' => 0, 'data' => ['streams' => []]];
            if ($mlbdOnly) return $none;
            $s = cd_resolve($p, $lang);
            if (!$s) return $none;
            $query = ['subjectId' => $s['id'], 'se' => $p['se'] ?? '0', 'ep' => $p['ep'] ?? '0', 'detailPath' => $s['path'], 'streamSignType' => 1];
            $opts = ['query' => $query, 'lang' => $lang, 'referer' => cd_detail_referer($s['id'], $s['path'])];
            [$play, $dl] = mb_all([['/subject/play', $opts], ['/subject/download', $opts]]);
            $pd = (is_object($play) && isset($play->data) && is_object($play->data)) ? $play->data : new stdClass();
            $dd = (is_object($dl) && isset($dl->data) && is_object($dl->data)) ? $dl->data : new stdClass();
            $streams = array_merge($pd->streams ?? [], array_map(function ($d) {
                if (is_object($d) && empty($d->format)) $d->format = 'MP4';
                return $d;
            }, $dd->downloads ?? []));
            $seen = [];
            $uniq = [];
            foreach ($streams as $x) {
                if (!is_object($x) || empty($x->url) || isset($seen[$x->url])) continue;
                $seen[$x->url] = true;
                $uniq[] = $x;
            }
            $data = clone $pd;
            $data->streams = $uniq;
            $data->captions = array_merge($pd->captions ?? [], $dd->captions ?? []);
            $data->headers = ['Referer' => CD_REFERER, 'User-Agent' => CD_UA];
            return ['code' => 0, 'data' => $data];
        }
        case '/api/v1/captions': {
            $id = $p['subjectId'] ?? '';
            $dp = cd_clean_path($p['detailPath'] ?? '');
            return mb('/subject/caption', ['query' => ['format' => 'MP4', 'id' => $p['streamId'] ?? '', 'subjectId' => $id, 'detailPath' => $dp], 'referer' => cd_detail_referer($id, $dp)]);
        }
        case '/api/v1/related':
            return mb('/subject/detail-rec', ['query' => ['subjectId' => $p['subjectId'] ?? '', 'page' => 1, 'perPage' => 18]]);
        case '/api/v1/comments':
            return mb('/post/list/subject', ['query' => ['id' => $p['subjectId'] ?? '', 'page' => 0, 'perPage' => 20]]);
        case '/api/v1/staff': {
            $staffId = $p['staffId'] ?? '';
            [$info, $works] = mb_all([
                ['/staff/staff-related', ['query' => ['staffId' => $staffId]]],
                ['/staff/subject-list', ['query' => ['perPage' => 24, 'page' => 1, 'staffId' => $staffId]]],
            ]);
            $data = (is_object($info) && isset($info->data) && is_object($info->data)) ? clone $info->data : new stdClass();
            $list = cd_items($works);
            if ($list) $data->items = $list;
            return ['code' => 0, 'data' => $data];
        }
        default:
            return null;
    }
}
