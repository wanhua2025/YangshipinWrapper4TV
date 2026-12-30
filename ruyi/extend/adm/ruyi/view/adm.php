<?php
/*
Sort:1
Hidden:false
Name:节目源管理
Url:ruyi_adm
Right:
Version:1.0
*/
if(!isset($islogin))header("Location: /");
require_once FCPATH.'include/class/RuyiParser.php';
require_once FCPATH.'include/class/RuyiMerger.php';

function getRuyiCfg() {
    $path = FCPATH . 'ruyi.json';
    if (!file_exists($path)) return ['version' => '1.0', 'sources' => [], 'epg_url' => ''];
    $cfg = json_decode(file_get_contents($path), true);
    return $cfg ?: ['version' => '1.0', 'sources' => []];
}
function saveRuyiCfg($cfg) {
    file_put_contents(FCPATH . 'ruyi.json', json_encode($cfg, JSON_UNESCAPED_UNICODE | JSON_PRETTY_PRINT));
}

$cfg = getRuyiCfg();
$action = isset($_GET['act']) ? $_GET['act'] : '';

// ===== 在任何 HTML 输出之前优先处理 ajax 的 check/clean，避免被框架头部污染 =====
if ($action === 'clean' || $action === 'check') {
    @set_time_limit(0);
    @ini_set('max_execution_time', '0');
    @ini_set('memory_limit', '256M');
    ignore_user_abort(true);

    $isAjax = isset($_GET['ajax']);

    $channels = [];
    $chData = [];
    $channelFile = FCPATH . 'channel.json';
    if (file_exists($channelFile)) {
        $chData = json_decode(file_get_contents($channelFile), true);
        if (is_array($chData) && isset($chData['channels'])) {
            $channels = $chData['channels'];
        }
    }
    $epgUrl = isset($chData['epg_url']) ? $chData['epg_url'] : (isset($cfg['epg_url']) ? $cfg['epg_url'] : '');

    if (empty($channels)) {
        $msg = '当前没有频道数据，请先添加订阅源并同步。';
        if ($isAjax) { header('Content-Type: application/json; charset=utf-8'); echo json_encode(['code'=>201,'msg'=>$msg], JSON_UNESCAPED_UNICODE); exit; }
        echo "<script>alert('".addslashes($msg)."');location.href='./?ruyi_adm';</script>"; exit;
    }

    $urlCount = 0;
    foreach ($channels as $ch) {
        if (isset($ch['sources']) && is_array($ch['sources'])) $urlCount += count($ch['sources']);
    }

    try {
        if ($action === 'check') {
            $res = RuyiMerger::checkLines($channels, 2);
            RuyiMerger::writeAll($res['channels'], $epgUrl, $cfg['sources']);
            $msg = '线路检查完成！共检测 ' . $urlCount . ' 条线路，清理无法播放 ' . $res['removed'] . ' 条，剩余可用 ' . $res['kept'] . ' 条（频道保留）。';
        } else {
            $before = count($channels);
            $cleaned = RuyiMerger::cleanInvalid($channels, 2);
            $after = count($cleaned);
            RuyiMerger::writeAll($cleaned, $epgUrl, $cfg['sources']);
            $msg = '清理完成！共检测 ' . $before . ' 个频道（' . $urlCount . ' 条线路），移除失效频道 ' . ($before - $after) . ' 个，剩余可正常播放 ' . $after . ' 个。';
        }
        if ($isAjax) {
            header('Content-Type: application/json; charset=utf-8');
            header('Cache-Control: no-cache, no-store');
            echo json_encode(['code'=>200,'msg'=>$msg,'channels'=>count($channels),'urls'=>$urlCount], JSON_UNESCAPED_UNICODE);
            exit;
        }
        echo "<script>alert('".addslashes($msg)."');location.href='./?ruyi_adm';</script>";
        exit;
    } catch (Exception $e) {
        $errMsg = '处理异常: ' . $e->getMessage() . ' (行 ' . $e->getLine() . ')';
        error_log('[ruyi ' . $action . '] ' . $errMsg);
        if ($isAjax) { header('Content-Type: application/json; charset=utf-8'); echo json_encode(['code'=>500,'msg'=>$errMsg], JSON_UNESCAPED_UNICODE); exit; }
        echo "<script>alert('".addslashes($errMsg)."');location.href='./?ruyi_adm';</script>";
        exit;
    }
}

$autoSyncEnabled = isset($cfg['settings']['auto_sync_enabled']) ? $cfg['settings']['auto_sync_enabled'] : true;
$autoSyncIntervalSec = isset($cfg['settings']['auto_sync_interval']) ? intval($cfg['settings']['auto_sync_interval']) : 3600;
$autoSyncIntervalMin = $autoSyncIntervalSec > 0 ? intval($autoSyncIntervalSec / 60) : 60;
$connectTimeout = isset($cfg['settings']['connect_timeout']) ? intval($cfg['settings']['connect_timeout']) : 8;
if ($connectTimeout < 1) $connectTimeout = 8;

if ($action === 'sync') {
    @set_time_limit(0);
    @ini_set('max_execution_time', '0');
    $enabled = array_filter($cfg['sources'], function($s) { return isset($s['enabled']) && $s['enabled']; });
    $result = RuyiMerger::mergeSources($enabled, $connectTimeout);
    $channelList = RuyiMerger::buildChannelList($result['merged']);
    RuyiMerger::writeAll($channelList, $result['epg_url'], $cfg['sources']);
    RuyiMerger::cleanupFiles($cfg['sources']);
    echo "<script>alert('同步完成！频道数：".count($channelList)."');location.href='./?ruyi_adm';</script>";
    exit;
}

if ($action === 'save_settings') {
    if (!isset($cfg['settings']) || !is_array($cfg['settings'])) $cfg['settings'] = [];
    $cfg['settings']['auto_sync_enabled'] = isset($_POST['auto_sync_enabled']) ? true : false;
    $minutes = isset($_POST['auto_sync_interval']) ? intval($_POST['auto_sync_interval']) : 60;
    if ($minutes < 1) $minutes = 60;
    $cfg['settings']['auto_sync_interval'] = $minutes * 60;
    $timeout = isset($_POST['connect_timeout']) ? intval($_POST['connect_timeout']) : 8;
    if ($timeout < 1) $timeout = 8;
    if ($timeout > 60) $timeout = 60;
    $cfg['settings']['connect_timeout'] = $timeout;
    saveRuyiCfg($cfg);
    echo "<script>alert('定时更新设置已保存！');location.href='./?ruyi_adm';</script>";
    exit;
}

if ($action === 'add') {
    $cfg['sources'][] = [
        'id' => 'src_' . substr(md5(time().rand()), 0, 10),
        'name' => isset($_POST['name']) ? trim($_POST['name']) : '',
        'type' => isset($_POST['type']) ? $_POST['type'] : 'remote',
        'format' => isset($_POST['format']) ? $_POST['format'] : 'm3u',
        'url' => isset($_POST['url']) ? trim($_POST['url']) : '',
        'file' => isset($_POST['file']) ? $_POST['file'] : '',
        'enabled' => true,
        'priority' => count($cfg['sources']) + 1,
    ];
    saveRuyiCfg($cfg);
    echo "<script>location.href='./?ruyi_adm';</script>";
    exit;
}

if ($action === 'del') {
    $id = $_GET['id'];
    $cfg['sources'] = array_values(array_filter($cfg['sources'], function($s) use ($id) { return $s['id'] !== $id; }));
    saveRuyiCfg($cfg);
    RuyiMerger::cleanupFiles($cfg['sources']);
    echo "<script>location.href='./?ruyi_adm';</script>";
    exit;
}

if ($action === 'toggle') {
    $id = $_GET['id'];
    foreach ($cfg['sources'] as &$s) { if ($s['id'] === $id) { $s['enabled'] = !$s['enabled']; break; } }
    unset($s);
    saveRuyiCfg($cfg);
    echo "<script>location.href='./?ruyi_adm';</script>";
    exit;
}

if ($action === 'upload' && $_FILES && isset($_FILES['ruyi_file'])) {
    $f = $_FILES['ruyi_file'];
    if ($f['error'] === UPLOAD_ERR_OK) {
        if (!is_dir(FCPATH . 'imports')) @mkdir(FCPATH . 'imports', 0755, true);
        $dest = FCPATH . 'imports/' . date('Ymd_His') . '_' . basename($f['name']);
        move_uploaded_file($f['tmp_name'], $dest);
        $ext = strtolower(pathinfo($f['name'], PATHINFO_EXTENSION));
        $name = pathinfo($f['name'], PATHINFO_FILENAME);
        $cfg['sources'][] = [
            'id' => 'src_' . substr(md5(time().rand()), 0, 10),
            'name' => '本地: ' . $name,
            'type' => 'local',
            'format' => in_array($ext, ['m3u','txt','xml']) ? $ext : 'm3u',
            'url' => '',
            'file' => basename($dest),
            'enabled' => true,
            'priority' => count($cfg['sources']) + 1,
        ];
        saveRuyiCfg($cfg);
        echo "<script>alert('上传成功！');location.href='./?ruyi_adm';</script>";
        exit;
    }
}

$channelCount = 0;
$genTime = 0;
if (file_exists(FCPATH . 'channel.json')) {
    $ch = json_decode(file_get_contents(FCPATH . 'channel.json'), true);
    if (is_array($ch)) { $channelCount = isset($ch['channels']) ? count($ch['channels']) : 0; $genTime = isset($ch['generated_at']) ? $ch['generated_at'] : 0; }
}

// 定时自动同步：无动作访问本页时，若数据已过期且启用了自动同步，则自动触发一次同步
if ($action === '' && $autoSyncEnabled && count($cfg['sources']) > 0 && (time() - $genTime) >= $autoSyncIntervalSec) {
    @set_time_limit(0);
    @ini_set('max_execution_time', '0');
    try {
        $enabled = array_filter($cfg['sources'], function($s) { return isset($s['enabled']) && $s['enabled']; });
        if (!empty($enabled)) {
            $result = RuyiMerger::mergeSources($enabled, $connectTimeout);
            $channelList = RuyiMerger::buildChannelList($result['merged']);
            RuyiMerger::writeAll($channelList, $result['epg_url'], $cfg['sources']);
            RuyiMerger::cleanupFiles($cfg['sources']);
            $channelCount = count($channelList);
            $genTime = time();
        }
    } catch (Exception $e) {
        error_log('[ruyi auto-sync] ' . $e->getMessage());
    }
}
?>

<div class="row">
    <div class="col-12">
        <div class="page-title-box">
            <h4 class="page-title">节目源管理</h4>
            <ol class="breadcrumb m-0">
                <li class="breadcrumb-item"><a href="javascript: void(0);">首页</a></li>
                <li class="breadcrumb-item active"><?php echo $title; ?></li>
            </ol>
        </div>
    </div>
</div>

<div class="row">
    <div class="col-md-3">
        <div class="card mini-stat bg-primary text-white">
            <div class="card-body">
                <div class="mb-3">
                    <h6 class="text-uppercase mb-0">订阅源数量</h6>
                </div>
                <div class="row">
                    <div class="col-12">
                        <h2 class="mb-0"><?php echo count($cfg['sources']); ?></h2>
                    </div>
                </div>
            </div>
        </div>
    </div>
    <div class="col-md-3">
        <div class="card mini-stat bg-success text-white">
            <div class="card-body">
                <div class="mb-3">
                    <h6 class="text-uppercase mb-0">合并频道数</h6>
                </div>
                <div class="row">
                    <div class="col-12">
                        <h2 class="mb-0"><?php echo $channelCount; ?></h2>
                    </div>
                </div>
            </div>
        </div>
    </div>
    <div class="col-md-6">
        <div class="card">
            <div class="card-body text-center">
                <a href="./?ruyi_adm&act=sync" class="btn btn-lg btn-primary"><i class="mdi mdi-sync"></i> 一键同步所有订阅源</a>
                <span class="text-muted ml-3">上次同步: <?php echo $genTime ? date('Y-m-d H:i:s', $genTime) : '从未'; ?></span>
            </div>
        </div>
    </div>
</div>

<div class="row">
    <div class="col-12">
        <div class="card">
            <div class="card-header font-weight-bold"><i class="mdi mdi-clock-outline"></i> 定时更新设置</div>
            <div class="card-body">
                <form method="post" action="./?ruyi_adm&act=save_settings" class="form-inline">
                    <label class="mr-3 mb-2"><input type="checkbox" name="auto_sync_enabled" value="1" <?php echo $autoSyncEnabled ? 'checked' : ''; ?>> 启用定时自动同步</label>
                    <label class="mr-3 mb-2">同步间隔 <input type="number" name="auto_sync_interval" class="form-control form-control-sm mx-1" value="<?php echo $autoSyncIntervalMin; ?>" min="1" style="width:90px"> 分钟</label>
                    <label class="mr-3 mb-2">下载超时 <input type="number" name="connect_timeout" class="form-control form-control-sm mx-1" value="<?php echo $connectTimeout; ?>" min="1" max="60" style="width:80px"> 秒</label>
                    <button type="submit" class="btn btn-sm btn-primary mb-2"><i class="mdi mdi-content-save"></i> 保存设置</button>
                </form>
                <div class="text-muted small mt-1">
                    启用后，系统会在订阅源数据过期时自动重新拉取订阅源并合并生成 <code>interface.m3u</code>、<code>txt</code>、<code>channel.json</code> 文件；
                    也可配置服务器计划任务（cron）定时访问 <code>/ruyi/ruyi_api.php?action=cron</code> 触发更新。
                    <?php if ($autoSyncEnabled && $genTime > 0): ?>
                    <span class="d-block mt-1">上次同步：<?php echo date('Y-m-d H:i:s', $genTime); ?>，下次自动同步时间：<?php echo date('Y-m-d H:i:s', $genTime + $autoSyncIntervalSec); ?></span>
                    <?php endif; ?>
                </div>
            </div>
        </div>
    </div>
</div>

<div class="row">
    <div class="col-12">
        <div class="card">
            <div class="card-header d-flex justify-content-between align-items-center">
                <span class="font-weight-bold">订阅源列表</span>
                <button class="btn btn-sm btn-success" data-toggle="modal" data-target="#addModal"><i class="mdi mdi-plus"></i> 添加远程源</button>
                <button class="btn btn-sm btn-info" data-toggle="modal" data-target="#uploadModal"><i class="mdi mdi-upload"></i> 上传本地文件</button>
            </div>
            <div class="card-body">
                <table class="table table-bordered table-hover">
                    <thead class="table-light">
                        <tr>
                            <th style="width:40px">#</th>
                            <th>名称</th>
                            <th style="width:80px">类型</th>
                            <th style="width:80px">格式</th>
                            <th>地址/文件</th>
                            <th style="width:80px">状态</th>
                            <th style="width:200px">操作</th>
                        </tr>
                    </thead>
                    <tbody>
                    <?php if (empty($cfg['sources'])): ?>
                        <tr><td colspan="7" class="text-center text-muted py-4">暂无订阅源，请先添加</td></tr>
                    <?php else: ?>
                        <?php foreach ($cfg['sources'] as $idx => $s): ?>
                        <tr>
                            <td><?php echo $idx+1; ?></td>
                            <td><?php echo htmlspecialchars($s['name']); ?></td>
                            <td><span class="badge badge-<?php echo $s['type']==='remote'?'primary':'secondary'; ?>"><?php echo $s['type']==='remote'?'远程':'本地'; ?></span></td>
                            <td><code><?php echo isset($s['format'])?$s['format']:'m3u'; ?></code></td>
                            <td class="text-truncate" style="max-width:300px">
                                <?php echo $s['type']==='remote' ? htmlspecialchars($s['url']) : htmlspecialchars($s['file']); ?>
                            </td>
                            <td>
                                <a href="./?ruyi_adm&act=toggle&id=<?php echo $s['id']; ?>"
                                   class="badge badge-<?php echo !empty($s['enabled'])?'success':'secondary'; ?>"><?php echo !empty($s['enabled'])?'启用':'禁用'; ?></a>
                            </td>
                            <td>
                                <a href="./?ruyi_adm&act=del&id=<?php echo $s['id']; ?>" class="btn btn-sm btn-danger" onclick="return confirm('确定删除?')"><i class="mdi mdi-delete"></i></a>
                            </td>
                        </tr>
                        <?php endforeach; ?>
                    <?php endif; ?>
                    </tbody>
                </table>
            </div>
        </div>
    </div>
</div>

<!-- 当前线路列表 -->
<?php
$channels = [];
$channelFile = FCPATH . 'channel.json';
if (file_exists($channelFile)) {
    $chData = json_decode(file_get_contents($channelFile), true);
    if (is_array($chData) && isset($chData['channels'])) {
        $channels = $chData['channels'];
    }
}
?>
<div class="row">
    <div class="col-12">
        <div class="card">
            <div class="card-header font-weight-bold d-flex justify-content-between align-items-center">
                <span>当前线路列表（共 <?php echo count($channels); ?> 个频道）</span>
                <div>
                    <a href="javascript:void(0)" class="btn btn-sm btn-warning" onclick="return ruyiRun('check','将逐条检测所有线路连接，清理无法播放的线路（保留频道），耗时较长，确认继续？');"><i class="mdi mdi-link-variant-off"></i> 线路检查</a>
                    <a href="javascript:void(0)" class="btn btn-sm btn-danger" onclick="return ruyiRun('clean','将逐个检测所有线路（连接超时 / 无法访问 / 无法正常播放），失效节目将被移除，耗时较长，确认继续？');"><i class="mdi mdi-broom"></i> 一键清理失效节目</a>
                    <a href="./?ruyi_adm&act=sync" class="btn btn-sm btn-primary"><i class="mdi mdi-sync"></i> 同步更新</a>
                </div>
            </div>
            <div class="card-body">
                <div class="table-responsive">
                    <table class="table table-bordered table-hover table-sm">
                        <thead class="table-light">
                            <tr>
                                <th style="width:40px">#</th>
                                <th>频道名称</th>
                                <th>可用线路</th>
                                <th style="width:120px">状态</th>
                            </tr>
                        </thead>
                        <tbody>
                        <?php if (empty($channels)): ?>
                            <tr><td colspan="4" class="text-center text-muted py-4">暂无频道数据，请先添加订阅源并同步</td></tr>
                        <?php else: ?>
                            <?php foreach ($channels as $cidx => $ch): ?>
                            <tr>
                                <td><?php echo $cidx+1; ?></td>
                                <td><?php echo htmlspecialchars(isset($ch['name'])?$ch['name']:'未知'); ?></td>
                                <td>
                                    <?php
                                    $urls = isset($ch['sources']) ? $ch['sources'] : [];
                                    if (!empty($urls)) {
                                        foreach ($urls as $ui => $u) {
                                            $label = '线路' . ($ui+1);
                                            if (isset($u['source_id'])) $label = $u['source_id'];
                                            $urlStr = isset($u['url']) ? $u['url'] : '';
                                            echo '<span class="badge badge-info mr-1" title="'.htmlspecialchars($urlStr).'">'.$label.'</span> ';
                                        }
                                    } else {
                                        echo '<span class="text-muted">无可用线路</span>';
                                    }
                                    ?>
                                </td>
                                <td>
                                    <?php
                                    $urlCount = !empty($urls) ? count($urls) : 0;
                                    if ($urlCount > 0) {
                                        echo '<span class="badge badge-success">可用</span>';
                                    } else {
                                        echo '<span class="badge badge-danger">失效</span>';
                                    }
                                    ?>
                                </td>
                            </tr>
                            <?php endforeach; ?>
                        <?php endif; ?>
                        </tbody>
                    </table>
                </div>
            </div>
        </div>
    </div>
</div>

<div class="row">
    <div class="col-12">
        <div class="card">
            <div class="card-header font-weight-bold">公开 API 地址</div>
            <div class="card-body">
                <table class="table table-sm">
                    <tr><td><code>/ruyi/interface.m3u</code></td><td>M3U 格式合并播放列表（标准，播放器可直接用）</td></tr>
                    <tr><td><code>/ruyi/txt</code></td><td>TXT 格式合并播放列表</td></tr>
                    <tr><td><code>/ruyi/channel.json</code></td><td>JSON 格式（含多线路信息，推荐客户端使用）</td></tr>
                    <tr><td><code>/ruyi/ruyi.json</code></td><td>订阅源配置元信息</td></tr>
                    <tr><td><code>/ruyi/ruyi_api.php?action=sources</code></td><td>自动缓存的频道列表（同 channel.json，首次访问会触发同步）</td></tr>
                    <tr><td><code>/ruyi/ruyi_api.php?action=sync</code></td><td>触发同步所有订阅源并重建输出文件</td></tr>
                    <tr><td><code>/ruyi/ruyi_api.php?action=cron</code></td><td>定时同步接口（供服务器 cron / 监控定时调用，自动重建输出文件并清理缓存）</td></tr>
                </table>
            </div>
        </div>
    </div>
</div>

<div class="modal fade" id="addModal" tabindex="-1">
    <div class="modal-dialog">
        <div class="modal-content">
            <form method="post" action="./?ruyi_adm&act=add">
                <div class="modal-header"><h5 class="modal-title">添加远程订阅源</h5><button type="button" class="close" data-dismiss="modal">&times;</button></div>
                <div class="modal-body">
                    <div class="mb-3"><label class="form-label">名称</label><input type="text" name="name" class="form-control" required placeholder="例如：央视影音接口"></div>
                    <div class="mb-3"><label class="form-label">URL</label><input type="url" name="url" class="form-control" required placeholder="http://.../interface.m3u"></div>
                    <div class="mb-3">
                        <label class="form-label">格式</label>
                        <select name="format" class="form-control">
                            <option value="m3u">M3U</option>
                            <option value="txt">TXT</option>
                            <option value="xml">XML (EPG)</option>
                        </select>
                    </div>
                    <input type="hidden" name="type" value="remote">
                </div>
                <div class="modal-footer"><button type="button" class="btn btn-secondary" data-dismiss="modal">取消</button><button type="submit" class="btn btn-primary">添加</button></div>
            </form>
        </div>
    </div>
</div>

<div class="modal fade" id="uploadModal" tabindex="-1">
    <div class="modal-dialog">
        <div class="modal-content">
            <form method="post" action="./?ruyi_adm&act=upload" enctype="multipart/form-data">
                <div class="modal-header"><h5 class="modal-title">上传本地文件</h5><button type="button" class="close" data-dismiss="modal">&times;</button></div>
                <div class="modal-body">
                    <div class="mb-3">
                        <label class="form-label">选择文件 (m3u / txt / xml)</label>
                        <input type="file" name="ruyi_file" class="form-control" required accept=".m3u,.txt,.xml">
                    </div>
                </div>
                <div class="modal-footer"><button type="button" class="btn btn-secondary" data-dismiss="modal">取消</button><button type="submit" class="btn btn-primary">上传</button></div>
            </form>
        </div>
    </div>
</div>

<script>
function ruyiShowBox(title, contentHtml, isError) {
    var old = document.getElementById('ruyiModalBox');
    if (old) old.remove();
    var box = document.createElement('div');
    box.id = 'ruyiModalBox';
    box.style.cssText = 'position:fixed;top:0;left:0;width:100%;height:100%;background:rgba(0,0,0,0.55);z-index:999999;display:flex;align-items:center;justify-content:center;';
    box.innerHTML = '<div style="background:#fff;width:520px;max-width:92%;border-radius:8px;overflow:hidden;box-shadow:0 4px 20px rgba(0,0,0,0.3);">'
        + '<div style="background:' + (isError ? '#dc3545' : '#0d6efd') + ';color:#fff;padding:12px 16px;font-weight:bold;font-size:15px;">' + title + '</div>'
        + '<div style="padding:16px;max-height:55vh;overflow:auto;font-size:13px;line-height:1.6;">' + contentHtml + '</div>'
        + '<div style="padding:10px 16px;background:#f8f9fa;text-align:right;border-top:1px solid #eee;">'
        + '<button onclick="document.getElementById(\'ruyiModalBox\').remove()" class="btn btn-sm btn-secondary">关闭</button>'
        + '</div></div>';
    document.body.appendChild(box);
}
function ruyiRun(act, confirmMsg) {
    if (!confirm(confirmMsg)) return false;
    var loadingHtml = '<div id="ruyiLoading" style="position:fixed;top:0;left:0;width:100%;height:100%;background:rgba(0,0,0,0.5);z-index:99999;display:flex;align-items:center;justify-content:center;">'
        + '<div style="background:#fff;padding:30px 40px;border-radius:8px;text-align:center;max-width:85%;">'
        + '<div class="spinner-border text-primary" style="width:3rem;height:3rem;" role="status"></div>'
        + '<div style="margin-top:15px;font-size:15px;color:#333;">正在检测线路，请稍候...</div>'
        + '<div style="margin-top:6px;font-size:12px;color:#999;">已启用并发探测，通常几十秒内完成，请勿关闭页面</div>'
        + '</div></div>';
    $('body').append(loadingHtml);
    $.ajax({
        url: './?ruyi_adm&act=' + act + '&ajax=1',
        type: 'GET',
        dataType: 'text',
        timeout: 180000,
        success: function(raw) {
            $('#ruyiLoading').remove();
            var res = null;
            try { res = JSON.parse(raw); } catch(e) {}
            if (res && res.msg) {
                if (res.code === 200) {
                    ruyiShowBox('完成', '<div style="color:#198754;">' + res.msg + '</div>', false);
                    setTimeout(function(){ location.reload(); }, 1500);
                } else {
                    ruyiShowBox('提示', res.msg, true);
                }
            } else {
                ruyiShowBox('返回异常', '服务器返回了非 JSON 内容，可能是 PHP 错误页。<br><br><b>响应片段：</b><br><pre style="background:#f4f4f4;padding:10px;border-radius:4px;white-space:pre-wrap;word-break:break-all;max-height:200px;overflow:auto;">' + $('<div>').text(raw.substring(0, 1500)).html() + '</pre>', true);
            }
        },
        error: function(xhr, status, err) {
            $('#ruyiLoading').remove();
            var detail = '状态: ' + status + '<br>错误: ' + (err || '(无)') + '<br>HTTP状态码: ' + xhr.status + ' ' + xhr.statusText;
            if (xhr.responseText) {
                detail += '<br><br><b>响应内容（可选中复制）：</b><br><pre style="background:#f4f4f4;padding:10px;border-radius:4px;white-space:pre-wrap;word-break:break-all;max-height:200px;overflow:auto;">' + $('<div>').text(xhr.responseText.substring(0, 2000)).html() + '</pre>';
            }
            ruyiShowBox('请求失败', detail, true);
        }
    });
    return false;
}
</script>