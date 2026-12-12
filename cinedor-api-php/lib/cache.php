<?php
// Small file cache in cache/ (answers for a minute, plus the MovieBox session token).

function cd_cache_file(string $key): string {
    return dirname(__DIR__) . '/cache/' . sha1($key) . '.json';
}

function cd_cache_get(string $key, int $maxAge): ?string {
    $f = cd_cache_file($key);
    if (!is_file($f) || filemtime($f) < time() - $maxAge) return null;
    $v = @file_get_contents($f);
    return $v === false ? null : $v;
}

function cd_cache_put(string $key, string $value): void {
    $f = cd_cache_file($key);
    @file_put_contents($f . '.tmp', $value, LOCK_EX);
    @rename($f . '.tmp', $f);
    // Now and then, drop files older than a day.
    if (mt_rand(1, 200) === 1) {
        foreach (glob(dirname(__DIR__) . '/cache/*.json') ?: [] as $old) {
            if (filemtime($old) < time() - 86400) @unlink($old);
        }
    }
}
