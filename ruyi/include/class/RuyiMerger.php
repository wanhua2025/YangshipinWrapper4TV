<?php
class RuyiMerger {

    public static function basePath() {
        if (defined('FCPATH')) return FCPATH;
        return str_replace('\\', '/', dirname(dirname(__DIR__))) . '/';
    }

    public static function fetchSource($url, $timeout = 10) {
        $ch = curl_init();
        curl_setopt($ch, CURLOPT_URL, $url);
        curl_setopt($ch, CURLOPT_RETURNTRANSFER, true);
        curl_setopt($ch, CURLOPT_CONNECTTIMEOUT, $timeout);
        curl_setopt($ch, CURLOPT_TIMEOUT, $timeout);
        curl_setopt($ch, CURLOPT_FOLLOWLOCATION, true);
        curl_setopt($ch, CURLOPT_USERAGENT, 'RuyiTV/1.0');
        curl_setopt($ch, CURLOPT_SSL_VERIFYPEER, false);
        curl_setopt($ch, CURLOPT_SSL_VERIFYHOST, false);
        $content = curl_exec($ch);
        $httpCode = curl_getinfo($ch, CURLINFO_HTTP_CODE);
        $error = curl_error($ch);
        curl_close($ch);
        if ($httpCode === 200 && $content !== false) return ['ok' => true, 'content' => $content, 'code' => $httpCode];
        return ['ok' => false, 'code' => $httpCode, 'error' => $error];
    }

    public static function mergeSources($sources, $timeout = 10) {
        $merged = [];
        $epgUrl = '';
        foreach ($sources as $source) {
            $content = '';
            if ($source['type'] === 'remote') {
                $result = self::fetchSource($source['url'], $timeout);
                if (!$result['ok']) continue;
                $content = $result['content'];
                @file_put_contents(self::basePath() . 'feeds/' . $source['id'] . '.txt', $content);
            } elseif ($source['type'] === 'local') {
                $path = self::basePath() . 'imports/' . $source['file'];
                if (!file_exists($path)) continue;
                $content = file_get_contents($path);
            }
            if ($content === '') continue;
            $format = isset($source['format']) ? $source['format'] : null;
            $groups = RuyiParser::parse($content, $format);
            if (isset($_SESSION['ruyi_epg_url']) && $_SESSION['ruyi_epg_url'] !== '') {
                $epgUrl = $_SESSION['ruyi_epg_url'];
                unset($_SESSION['ruyi_epg_url']);
            }
            foreach ($groups as $group => $channels) {
                foreach ($channels as $ch) {
                    $key = self::normalizeName($ch['name']);
                    if (!isset($merged[$key])) {
                        $merged[$key] = [
                            'name' => $ch['name'],
                            'group' => $group,
                            'logo' => $ch['logo'],
                            'tvg_id' => $ch['tvg_id'],
                            'sources' => [],
                        ];
                    }
                    $already = false;
                    foreach ($merged[$key]['sources'] as $s) {
                        if ($s['url'] === $ch['url']) { $already = true; break; }
                    }
                    if (!$already) {
                        $merged[$key]['sources'][] = [
                            'url' => $ch['url'],
                            'source_id' => $source['id'],
                        ];
                    }
                }
            }
        }
        if ($epgUrl !== '') {
            $cfgPath = self::basePath() . 'ruyi.json';
            $cfg = [];
            if (file_exists($cfgPath)) {
                $d = json_decode(file_get_contents($cfgPath), true);
                if (is_array($d)) $cfg = $d;
            }
            $cfg['epg_url'] = $epgUrl;
            file_put_contents($cfgPath, json_encode($cfg, JSON_UNESCAPED_UNICODE | JSON_PRETTY_PRINT));
        }
        return ['merged' => $merged, 'epg_url' => $epgUrl];
    }

    public static function normalizeName($name) {
        $name = preg_replace('/\s+/', '', $name);
        $name = str_replace(['高清', 'HD', '流畅', '标清', '4K', '8K', '超清'], '', $name);
        return $name;
    }

    public static function buildChannelList($merged) {
        $result = [];
        foreach ($merged as $key => $ch) {
            $result[] = [
                'name' => $ch['name'],
                'group' => $ch['group'],
                'logo' => $ch['logo'],
                'tvg_id' => $ch['tvg_id'],
                'sources' => $ch['sources'],
                'main_url' => isset($ch['sources'][0]) ? $ch['sources'][0]['url'] : '',
            ];
        }
        usort($result, function($a, $b) {
            if ($a['group'] !== $b['group']) return strcmp($a['group'], $b['group']);
            return strcmp($a['name'], $b['name']);
        });
        return $result;
    }

    public static function buildM3U($channelList, $epgUrl = '') {
        $header = '#EXTM3U';
        if ($epgUrl !== '') $header .= ' x-tvg-url="' . $epgUrl . '"';
        $lines = [$header];
        foreach ($channelList as $ch) {
            $attrs = '';
            if ($ch['tvg_id'] !== '') $attrs .= ' tvg-id="' . $ch['tvg_id'] . '"';
            if ($ch['tvg_id'] !== '') $attrs .= ' tvg-name="' . $ch['tvg_id'] . '"';
            if ($ch['logo'] !== '') $attrs .= ' tvg-logo="' . $ch['logo'] . '"';
            $attrs .= ' group-title="' . $ch['group'] . '"';
            $lines[] = '#EXTINF:-1' . $attrs . ',' . $ch['name'];
            $lines[] = $ch['main_url'];
        }
        return implode("\n", $lines);
    }

    public static function buildTXT($channelList) {
        $lines = [];
        $lastGroup = '';
        foreach ($channelList as $ch) {
            if ($ch['group'] !== $lastGroup) {
                $lines[] = $ch['group'] . '#genre#';
                $lastGroup = $ch['group'];
            }
            $lines[] = $ch['name'] . ',' . $ch['main_url'];
        }
        return implode("\n", $lines);
    }

    public static function writeAll($channelList, $epgUrl, $sources) {
        self::ensureDirs();
        $base = self::basePath();
        $json = [
            'version' => '1.0',
            'generated_at' => time(),
            'epg_url' => $epgUrl,
            'channels' => $channelList,
            'sources_config' => $sources,
        ];
        file_put_contents($base . 'channel.json', json_encode($json, JSON_UNESCAPED_UNICODE | JSON_PRETTY_PRINT));
        file_put_contents($base . 'interface.m3u', self::buildM3U($channelList, $epgUrl));
        file_put_contents($base . 'txt', self::buildTXT($channelList));
        self::updateRuyiJsonMeta($epgUrl, count($channelList));
    }

    public static function ensureDirs() {
        $base = self::basePath();
        if (!is_dir($base . 'feeds')) @mkdir($base . 'feeds', 0755, true);
        if (!is_dir($base . 'imports')) @mkdir($base . 'imports', 0755, true);
    }

    public static function cleanupFiles($sources = []) {
        $base = self::basePath();
        self::ensureDirs();
        $feedIds = [];
        $keepImports = [];
        foreach ($sources as $s) {
            if (!isset($s['id'])) continue;
            if (isset($s['type']) && $s['type'] === 'remote') {
                $feedIds[$s['id']] = true;
            }
            if (isset($s['type']) && $s['type'] === 'local' && !empty($s['file'])) {
                $keepImports[basename($s['file'])] = true;
            }
        }
        $feeds = glob($base . 'feeds/*.txt');
        if (is_array($feeds)) {
            foreach ($feeds as $f) {
                $bn = basename($f, '.txt');
                if (!isset($feedIds[$bn])) @unlink($f);
            }
        }
        $imports = glob($base . 'imports/*');
        if (is_array($imports)) {
            foreach ($imports as $f) {
                if (is_file($f) && !isset($keepImports[basename($f)])) @unlink($f);
            }
        }
    }

    public static function updateRuyiJsonMeta($epgUrl, $count) {
        $base = self::basePath();
        $cfg = [];
        $path = $base . 'ruyi.json';
        if (file_exists($path)) {
            $decoded = json_decode(file_get_contents($path), true);
            if (is_array($decoded)) $cfg = $decoded;
        }
        $cfg['epg_url'] = $epgUrl;
        $cfg['channels_count'] = $count;
        $cfg['generated_at'] = time();
        file_put_contents($path, json_encode($cfg, JSON_UNESCAPED_UNICODE | JSON_PRETTY_PRINT));
    }

    public static function probeUrl($url, $timeout = 2) {
        $url = trim($url);
        if ($url === '') return false;
        $result = self::probeBatch([$url], $timeout, 1);
        return isset($result[$url]) ? $result[$url] : false;
    }

    private static function isPlayable($httpCode, $body, $url) {
        if ($httpCode < 200 || $httpCode >= 400) return false;

        $head = strtolower(substr($body, 0, 512));
        // 明显是 HTML 错误页/登录页，而非媒体流
        if (strpos($head, '<!doctype html') !== false || strpos($head, '<html') !== false) {
            return false;
        }
        // m3u8 播放列表需包含分片/流标记，否则视为无法正常播放
        if (strpos(strtolower($url), '.m3u8') !== false || strpos($head, '#extm3u') !== false) {
            $low = strtolower($body);
            return strpos($low, '#extinf') !== false || strpos($low, '#ext-x-') !== false;
        }
        return true;
    }

    public static function probeBatch($urls, $timeout = 2, $concurrency = 80) {
        $results = [];
        $queue = [];
        $seen = [];
        foreach ($urls as $u) {
            $u = trim($u);
            if ($u === '') continue;
            $scheme = parse_url($u, PHP_URL_SCHEME);
            if ($scheme === false || $scheme === null) {
                // 无法解析为有效URL，判为失效
                $results[$u] = false;
                continue;
            }
            $scheme = strtolower($scheme);
            if (!in_array($scheme, ['http', 'https'], true)) {
                // rtsp/rtmp/udp 等非 HTTP 协议无法用 HTTP 探测，默认保留
                $results[$u] = true;
                continue;
            }
            if (!isset($seen[$u])) {
                $seen[$u] = true;
                $queue[] = $u;
            }
        }
        $total = count($queue);
        for ($offset = 0; $offset < $total; $offset += $concurrency) {
            $batch = array_slice($queue, $offset, $concurrency);
            $mh = curl_multi_init();
            $handles = [];
            $bodies = [];
            foreach ($batch as $i => $u) {
                $ch = curl_init();
                curl_setopt($ch, CURLOPT_URL, $u);
                curl_setopt($ch, CURLOPT_CONNECTTIMEOUT, $timeout);
                curl_setopt($ch, CURLOPT_TIMEOUT, $timeout);
                curl_setopt($ch, CURLOPT_FOLLOWLOCATION, true);
                curl_setopt($ch, CURLOPT_USERAGENT, 'RuyiTV/1.0');
                curl_setopt($ch, CURLOPT_SSL_VERIFYPEER, false);
                curl_setopt($ch, CURLOPT_SSL_VERIFYHOST, false);
                curl_setopt($ch, CURLOPT_RETURNTRANSFER, false);
                $bodies[$i] = '';
                curl_setopt($ch, CURLOPT_WRITEFUNCTION, function($curl, $data) use (&$bodies, $i) {
                    $bodies[$i] .= $data;
                    if (strlen($bodies[$i]) > 8192) return 0; // 收到足够字节即中止下载
                    return strlen($data);
                });
                curl_multi_add_handle($mh, $ch);
                $handles[$i] = $ch;
            }
            do {
                $status = curl_multi_exec($mh, $running);
                if ($running) curl_multi_select($mh, 0.05);
            } while ($running && $status === CURLM_OK);
            foreach ($handles as $i => $ch) {
                $code = (int)curl_getinfo($ch, CURLINFO_HTTP_CODE);
                $results[$batch[$i]] = self::isPlayable($code, $bodies[$i], $batch[$i]);
                curl_multi_remove_handle($mh, $ch);
                curl_close($ch);
            }
            curl_multi_close($mh);
        }
        return $results;
    }

    public static function checkLines($channelList, $timeout = 2) {
        $allUrls = [];
        foreach ($channelList as $ch) {
            if (isset($ch['sources']) && is_array($ch['sources'])) {
                foreach ($ch['sources'] as $src) {
                    if (isset($src['url'])) $allUrls[] = $src['url'];
                }
            }
        }
        $result = self::probeBatch($allUrls, $timeout);
        $checked = [];
        $removedTotal = 0;
        $keptTotal = 0;
        foreach ($channelList as $ch) {
            $validSources = [];
            if (isset($ch['sources']) && is_array($ch['sources'])) {
                foreach ($ch['sources'] as $src) {
                    if (!isset($src['url'])) { $removedTotal++; continue; }
                    if (isset($result[$src['url']]) && $result[$src['url']]) {
                        $validSources[] = $src;
                        $keptTotal++;
                    } else {
                        $removedTotal++;
                    }
                }
            }
            $ch['sources'] = $validSources;
            $ch['main_url'] = !empty($validSources) ? $validSources[0]['url'] : '';
            $checked[] = $ch;
        }
        return ['channels' => $checked, 'removed' => $removedTotal, 'kept' => $keptTotal];
    }

    public static function cleanInvalid($channelList, $timeout = 2) {
        $allUrls = [];
        foreach ($channelList as $ch) {
            if (isset($ch['sources']) && is_array($ch['sources'])) {
                foreach ($ch['sources'] as $src) {
                    if (isset($src['url'])) $allUrls[] = $src['url'];
                }
            }
        }
        $result = self::probeBatch($allUrls, $timeout);
        $cleaned = [];
        foreach ($channelList as $ch) {
            if (!isset($ch['sources']) || !is_array($ch['sources'])) continue;
            $validSources = [];
            foreach ($ch['sources'] as $src) {
                if (!isset($src['url'])) continue;
                if (isset($result[$src['url']]) && $result[$src['url']]) {
                    $validSources[] = $src;
                }
            }
            if (empty($validSources)) continue; // 全部线路失效，移除该频道
            $ch['sources'] = $validSources;
            $ch['main_url'] = $validSources[0]['url'];
            $cleaned[] = $ch;
        }
        return $cleaned;
    }
}