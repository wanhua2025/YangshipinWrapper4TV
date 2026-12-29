<?php
if(!function_exists('get_app_versions')){
    function get_app_versions($appid){
        try {
            $rows = Db::table('app_version')->where(['appid'=>$appid])->order('sort asc, id asc')->select();
            return $rows ?: [];
        } catch (Exception $e) {
            return [];
        }
    }
}
$versions_list = get_app_versions($res['id']);
$versions_json = json_encode($versions_list, JSON_UNESCAPED_UNICODE);
?>
<div class="eruyi-fgx-z">
    <div class="eruyi-fgx-x"></div>
    <div class="eruyi-fgx-s"></div>
</div>
<div style="padding:15px 0;">
    <div style="display:flex;align-items:center;justify-content:space-between;margin-bottom:10px;">
        <label style="font-size:16px;font-weight:bold;">📦 多版本通道管理</label>
        <button type="button" class="btn btn-success btn-sm" onclick="showAddVersionModal()">＋ 添加新版本</button>
    </div>
    <p class="text-muted" style="margin-bottom:15px;font-size:12px;">
        APP 启动时会根据 <code>SDK版本</code> / <code>是否TV</code> 自动匹配最优版本通道，也可手动指定 channel 参数
    </p>
</div>

<div id="versionsTable" style="overflow-x:auto;">
    <table class="table table-bordered table-sm" style="width:100%;font-size:13px;margin-bottom:0;">
        <thead style="background:#f5f5f5;">
            <tr>
                <th style="width:40px;">ID</th>
                <th style="width:120px;">通道名称</th>
                <th style="width:100px;">标识tag</th>
                <th style="width:110px;">SDK范围</th>
                <th style="width:80px;">设备</th>
                <th style="width:80px;">版本号</th>
                <th>更新地址</th>
                <th style="width:60px;">状态</th>
                <th style="width:100px;">操作</th>
            </tr>
        </thead>
        <tbody id="versionsTbody">
        <?php if(empty($versions_list)): ?>
            <tr><td colspan="9" style="text-align:center;padding:30px;color:#999;">暂无版本通道，请点击右上角"＋ 添加新版本"</td></tr>
        <?php else: ?>
            <?php foreach($versions_list as $v): ?>
            <tr id="vrow_<?php echo intval($v['id']); ?>">
                <td><?php echo intval($v['id']); ?></td>
                <td><strong><?php echo htmlspecialchars($v['name'], ENT_QUOTES, 'UTF-8'); ?></strong></td>
                <td><code><?php echo htmlspecialchars($v['tag'], ENT_QUOTES, 'UTF-8'); ?></code></td>
                <td><?php echo ($v['min_sdk']==0?'不限':intval($v['min_sdk'])) . ' ~ ' . ($v['max_sdk']==0?'不限':intval($v['max_sdk'])); ?></td>
                <td>
                    <?php if($v['is_tv']=='1'): ?><span class="badge badge-info">📺TV</span><?php endif; ?>
                    <?php if($v['is_phone']=='1'): ?><span class="badge badge-success">📱手机</span><?php endif; ?>
                    <?php if($v['is_tv']!='1' && $v['is_phone']!='1'): ?><span class="text-muted">不限</span><?php endif; ?>
                </td>
                <td><?php echo htmlspecialchars($v['version'], ENT_QUOTES, 'UTF-8'); ?></td>
                <td style="max-width:200px;overflow:hidden;text-overflow:ellipsis;white-space:nowrap;" title="<?php echo htmlspecialchars($v['url'], ENT_QUOTES, 'UTF-8'); ?>">
                    <?php echo !empty($v['url']) ? htmlspecialchars($v['url'], ENT_QUOTES, 'UTF-8') : '<span class="text-muted">未设置</span>'; ?>
                </td>
                <td>
                    <label class="switch">
                        <input type="checkbox" <?php echo $v['state']=='y'?'checked':''; ?> onchange="toggleVersion(<?php echo intval($v['id']); ?>)">
                        <span class="slider"></span>
                    </label>
                </td>
                <td>
                    <button class="btn btn-xs btn-info" onclick="editVersion(<?php echo intval($v['id']); ?>)">编辑</button>
                    <button class="btn btn-xs btn-danger" onclick="deleteVersion(<?php echo intval($v['id']); ?>)">删除</button>
                </td>
            </tr>
            <?php endforeach; ?>
        <?php endif; ?>
        </tbody>
    </table>
</div>

<style>
.switch{position:relative;display:inline-block;width:36px;height:20px;}
.switch input{opacity:0;width:0;height:0;}
.slider{position:absolute;cursor:pointer;top:0;left:0;right:0;bottom:0;background-color:#ccc;border-radius:20px;transition:.3s;}
.slider:before{position:absolute;content:"";height:16px;width:16px;left:2px;bottom:2px;background-color:#fff;border-radius:50%;transition:.3s;}
input:checked+.slider{background-color:#28a745;}
input:checked+.slider:before{transform:translateX(16px);}
</style>

<div id="versionModal" style="display:none;position:fixed;top:0;left:0;width:100%;height:100%;background:rgba(0,0,0,.5);z-index:9999;">
    <div style="max-width:550px;margin:80px auto;background:#fff;border-radius:8px;padding:25px;box-shadow:0 10px 40px rgba(0,0,0,.3);">
        <h4 id="vModalTitle" style="margin:0 0 20px 0;">添加版本通道</h4>
        <div class="form-row">
            <div class="form-group col-md-6">
                <label>通道名称 *</label>
                <input type="text" id="v_name" class="form-control" placeholder="如: 安卓4.4更新专版">
            </div>
            <div class="form-group col-md-6">
                <label>标识tag *</label>
                <input type="text" id="v_tag" class="form-control" placeholder="如: android44 (英文)">
            </div>
        </div>
        <div class="form-row">
            <div class="form-group col-md-3">
                <label>最低SDK</label>
                <input type="number" id="v_min_sdk" class="form-control" placeholder="0不限" value="0">
            </div>
            <div class="form-group col-md-3">
                <label>最高SDK</label>
                <input type="number" id="v_max_sdk" class="form-control" placeholder="0不限" value="0">
            </div>
            <div class="form-group col-md-3">
                <label>仅TV</label>
                <select id="v_is_tv" class="form-control"><option value="0">不限</option><option value="1">仅TV</option></select>
            </div>
            <div class="form-group col-md-3">
                <label>仅手机</label>
                <select id="v_is_phone" class="form-control"><option value="0">不限</option><option value="1">仅手机</option></select>
            </div>
        </div>
        <div class="form-row">
            <div class="form-group col-md-4">
                <label>版本号 *</label>
                <input type="text" id="v_version" class="form-control" placeholder="如: 2.02">
            </div>
            <div class="form-group col-md-2">
                <label>排序</label>
                <input type="number" id="v_sort" class="form-control" value="0">
            </div>
            <div class="form-group col-md-3">
                <label>强制更新</label>
                <select id="v_compel" class="form-control"><option value="0">否</option><option value="1">是</option></select>
            </div>
            <div class="form-group col-md-3">
                <label>状态</label>
                <select id="v_state" class="form-control"><option value="y">开启</option><option value="n">关闭</option></select>
            </div>
        </div>
        <div class="form-group">
            <label>下载地址</label>
            <input type="text" id="v_url" class="form-control" placeholder="直链APK地址 (可选留空)">
        </div>
        <div class="form-group">
            <label>更新说明</label>
            <textarea id="v_update_notes" class="form-control" rows="3" placeholder="版本更新内容"></textarea>
        </div>
        <input type="hidden" id="v_edit_id" value="">
        <div style="text-align:right;margin-top:20px;">
            <button type="button" class="btn btn-default" onclick="closeVersionModal()" style="margin-right:10px;">取消</button>
            <button type="button" class="btn btn-primary" onclick="saveVersion()">保存</button>
        </div>
    </div>
</div>

<script>
var VERSION_API = '../../version_api.php?appid=' + <?php echo intval($res['id']); ?> + '&';
var VERSIONS_DATA = <?php echo $versions_json; ?>;

function getVersionById(id){
    for(var i=0;i<VERSIONS_DATA.length;i++){
        if(VERSIONS_DATA[i].id == id) return VERSIONS_DATA[i];
    }
    return null;
}

function showAddVersionModal(){
    $('#vModalTitle').text('添加版本通道');
    $('#v_name,#v_tag,#v_url,#v_update_notes').val('');
    $('#v_min_sdk,#v_max_sdk').val(0);
    $('#v_version').val('');
    $('#v_sort').val(0);
    $('#v_is_tv,#v_is_phone,#v_compel').val('0');
    $('#v_state').val('y');
    $('#v_edit_id').val('');
    $('#versionModal').show();
}
function closeVersionModal(){ $('#versionModal').hide(); }

function editVersion(id){
    var v = getVersionById(id);
    if(!v){ alert('找不到数据'); return; }
    $('#vModalTitle').text('编辑版本通道 - ' + v.name);
    $('#v_name').val(v.name);
    $('#v_tag').val(v.tag);
    $('#v_min_sdk').val(v.min_sdk || 0);
    $('#v_max_sdk').val(v.max_sdk || 0);
    $('#v_is_tv').val(v.is_tv);
    $('#v_is_phone').val(v.is_phone);
    $('#v_version').val(v.version);
    $('#v_url').val(v.url);
    $('#v_update_notes').val(v.update_notes);
    $('#v_sort').val(v.sort || 0);
    $('#v_compel').val(v.compel);
    $('#v_state').val(v.state);
    $('#v_edit_id').val(v.id);
    $('#versionModal').show();
}

function saveVersion(){
    var id = $('#v_edit_id').val();
    var data = {
        name: $('#v_name').val(),
        tag: $('#v_tag').val(),
        min_sdk: $('#v_min_sdk').val(),
        max_sdk: $('#v_max_sdk').val(),
        is_tv: $('#v_is_tv').val(),
        is_phone: $('#v_is_phone').val(),
        version: $('#v_version').val(),
        url: $('#v_url').val(),
        update_notes: $('#v_update_notes').val(),
        sort: $('#v_sort').val(),
        compel: $('#v_compel').val(),
        state: $('#v_state').val()
    };
    if(!data.name || !data.tag){ alert('通道名称和标识不能为空'); return; }
    if(!data.version){ alert('版本号不能为空'); return; }

    var sub = id ? 'update' : 'add';
    if(id) data.id = id;

    $.ajax({
        url: VERSION_API + 'sub=' + sub,
        type: 'POST',
        data: data,
        dataType: 'json',
        success: function(r){
            if(r.code === 200){
                alert('✅ 保存成功！刷新页面查看');
                closeVersionModal();
                location.reload();
            } else {
                alert('❌ 失败: ' + (r.msg || '未知错误'));
            }
        },
        error: function(xhr){ alert('❌ 请求失败: ' + xhr.status); }
    });
}

function toggleVersion(id){
    $.ajax({
        url: VERSION_API + 'sub=toggle',
        type: 'POST',
        data: { id: id },
        dataType: 'json',
        success: function(r){
            if(r.code !== 200){ alert('操作失败'); location.reload(); }
        },
        error: function(){ location.reload(); }
    });
}

function deleteVersion(id){
    if(!confirm('确定删除此版本通道？')) return;
    $.ajax({
        url: VERSION_API + 'sub=delete',
        type: 'POST',
        data: { id: id },
        dataType: 'json',
        success: function(r){
            if(r.code === 200){
                $('#vrow_' + id).fadeOut(300, function(){ $(this).remove(); });
            } else {
                alert('删除失败: ' + (r.msg || ''));
            }
        },
        error: function(){ alert('请求失败'); }
    });
}
</script>