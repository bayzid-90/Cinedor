<?php
// Status checks for the status page: one check per call, each with its own time limit.

const CD_CF_SERVER1 = 'https://serverofficial.cinedor.workers.dev';
const CD_CF_SERVER2 = ['https://cinedor-server2.khanbhai19u.workers.dev', 'https://serverofficial2.cinedor.workers.dev'];

function cd_remote(string $url): array {
    $ch = curl_init($url);
    curl_setopt_array($ch, [CURLOPT_RETURNTRANSFER => true, CURLOPT_TIMEOUT => 9, CURLOPT_CONNECTTIMEOUT => 5,
        CURLOPT_ENCODING => '', CURLOPT_HTTPHEADER => ['User-Agent: CinedorStatus/1.0', 'Accept: application/json']]);
    $text = curl_exec($ch);
    $status = curl_getinfo($ch, CURLINFO_RESPONSE_CODE);
    $err = curl_error($ch);
    curl_close($ch);
    if ($text === false) throw new Exception('fetch failed: ' . $err);
    $body = json_decode($text, true);
    if ($status < 200 || $status >= 300) {
        $msg = is_array($body) ? ($body['error'] ?? ($body['message'] ?? '')) : substr($text, 0, 160);
        throw new Exception("HTTP $status: $msg");
    }
    return is_array($body) ? $body : [];
}

function cd_count($b, array $paths): int {
    foreach ($paths as $path) {
        $v = $b;
        foreach (explode('.', $path) as $k) {
            if (is_object($v)) $v = $v->$k ?? null;
            elseif (is_array($v)) $v = $v[$k] ?? null;
            else { $v = null; break; }
        }
        if (is_array($v)) return count($v);
    }
    return 0;
}

function cd_explain(string $m): string {
    if (preg_match('/timeout|timed out/i', $m)) return 'সময়মতো উত্তর দেয়নি (timeout): সার্ভার খুব ধীর বা বন্ধ।';
    if (preg_match('/429|rate.?limit/i', $m)) return 'MovieBox এই সার্ভারকে block করেছে (429 rate-limited)।';
    if (preg_match('/HTTP 40[13]/', $m)) return 'ঢুকতে দিচ্ছে না (401/403): key ভুল বা block।';
    if (preg_match('/HTTP 404/', $m)) return 'এই ঠিকানা পাওয়া যায়নি (404): পুরনো কোড বা ভুল ঠিকানা।';
    if (preg_match('/All hosts failed|bot check/i', $m)) return 'MovieLinkBD এর কোনো ঠিকানা উত্তর দেয়নি বা bot check দিয়েছে।';
    if (preg_match('/HTTP 5\d\d|unavailable/i', $m)) return 'পেছনের সাইট উত্তর দিচ্ছে না (5xx)।';
    if (preg_match('/fetch failed|resolve|connect/i', $m)) return 'সার্ভারে পৌঁছানো যায়নি: ঠিকানা বন্ধ, নেট সমস্যা, বা hosting বাইরে যেতে দেয় না।';
    if (preg_match('/empty/i', $m)) return 'উত্তর দিয়েছে কিন্তু ভেতরে কিছু নেই (খালি লিস্ট)।';
    return 'অজানা সমস্যা।';
}

function cd_checks(): array {
    $empty = function (string $what) { throw new Exception("empty: no $what"); };
    return [
        's1-home' => function () use ($empty) {
            $n = cd_count(cd_handle_s1('/api/v1/home', []), ['data.operatingList', 'data.items', 'data.sections']);
            return $n ? "$n sections on Home" : $empty('home sections');
        },
        's1-search' => function () use ($empty) {
            $n = cd_count(cd_handle_s1('/api/v1/search', ['q' => 'avatar']), ['data.items']);
            return $n ? "$n results for \"avatar\"" : $empty('search results');
        },
        's1-stream' => function () use ($empty) {
            $it = null;
            foreach (cd_items(cd_handle_s1('/api/v1/search', ['q' => 'lucifer'])) as $x) if (!empty($x->subjectId)) { $it = $x; break; }
            if (!$it) return $empty('title to test');
            $tv = ($it->subjectType ?? 0) == 2;
            $r = cd_handle_s1('/api/v1/stream', ['subjectId' => (string)$it->subjectId, 'detailPath' => (string)($it->detailPath ?? ''),
                'se' => $tv ? '1' : '0', 'ep' => $tv ? '1' : '0']);
            $n = cd_count($r, ['data.streams']);
            return $n ? "$n video links for \"{$it->title}\"" : $empty('video links');
        },
        'cf1-search' => function () use ($empty) {
            $n = cd_count(cd_remote(CD_CF_SERVER1 . '/api/v1/search?q=avatar'), ['data.items']);
            return $n ? "$n results for \"avatar\"" : $empty('search results');
        },
        'cf2a-search' => function () use ($empty) {
            $n = cd_count(cd_remote(CD_CF_SERVER2[0] . '/search?q=pushpa'), ['items']);
            return $n ? "$n results for \"pushpa\"" : $empty('search results');
        },
        'cf2b-search' => function () use ($empty) {
            $n = cd_count(cd_remote(CD_CF_SERVER2[1] . '/search?q=pushpa'), ['items']);
            return $n ? "$n results for \"pushpa\"" : $empty('search results');
        },
    ];
}

function cd_run_check(string $id): array {
    $checks = cd_checks();
    if (!isset($checks[$id])) return ['error' => 'unknown check', 'checks' => array_keys($checks)];
    $t0 = microtime(true);
    try {
        $info = $checks[$id]();
        return ['id' => $id, 'ok' => true, 'ms' => (int)((microtime(true) - $t0) * 1000), 'info' => $info];
    } catch (Throwable $e) {
        $m = (string)$e->getMessage();
        return ['id' => $id, 'ok' => false, 'ms' => (int)((microtime(true) - $t0) * 1000), 'error' => substr($m, 0, 300), 'problem' => cd_explain($m)];
    }
}
