<?php
/*
 Name:版本通道管理 - 后台专用 API
 Access: extend/adm/version_api.php (需登录态)
*/
session_start();
if(!isset($_SESSION['islogin']) || $_SESSION['islogin'] != true){
    header('Content-Type: application/json');
    echo json_encode(['code'=>401,'msg'=>'未登录']);
    exit;
}

if(!file_exists(dirname(__FILE__).'/../../include/db.config.php')){
    header('Content-Type: application/json');
    echo json_encode(['code'=>500,'msg'=>'数据库配置不存在']);
    exit;
}

require_once dirname(__FILE__).'/../../include/db.config.php';
require_once dirname(__FILE__).'/../../include/db.php';

$appid = isset($_REQUEST['appid']) ? intval($_REQUEST['appid']) : 0;
$sub = isset($_REQUEST['sub']) ? $_REQUEST['sub'] : 'list';

header('Content-Type: application/json; charset=utf-8');

$DP = isset($DP) ? $DP : 'yyys_';

function jout($code, $msg='', $data=null){
    echo json_encode(['code'=>$code,'msg'=>$msg,'data'=>$data], JSON_UNESCAPED_UNICODE);
    exit;
}

try {
    switch($sub){
        case 'list':
            if(!$appid) jout(400,'缺少appid');
            $rows = Db::table('app_version')->where(['appid'=>$appid])->order('sort asc, id asc')->select();
            jout(200,'ok', $rows);

        case 'add':
            if(!$appid) jout(400,'缺少appid');
            $name = trim($_POST['name'] ?? '');
            $tag = trim($_POST['tag'] ?? '');
            if(!$name || !$tag) jout(400,'名称和标识不能为空');
            $exists = Db::table('app_version')->where(['appid'=>$appid,'tag'=>$tag])->find();
            if($exists) jout(400,'标识已存在');
            $id = Db::table('app_version')->insert([
                'appid'=>$appid,
                'name'=>$name,
                'tag'=>$tag,
                'version'=>trim($_POST['version'] ?? '1.0'),
                'url'=>trim($_POST['url'] ?? ''),
                'update_notes'=>$_POST['update_notes'] ?? '',
                'min_sdk'=>intval($_POST['min_sdk'] ?? 0),
                'max_sdk'=>intval($_POST['max_sdk'] ?? 0),
                'is_tv'=>intval($_POST['is_tv'] ?? 0) ? '1' : '0',
                'is_phone'=>intval($_POST['is_phone'] ?? 0) ? '1' : '0',
                'state'=>($_POST['state'] ?? 'y')=='y' ? 'y' : 'n',
                'compel'=>intval($_POST['compel'] ?? 0) ? '1' : '0',
                'sort'=>intval($_POST['sort'] ?? 0),
                'createtime'=>time()
            ]);
            jout(200,'添加成功',['id'=>$id]);

        case 'update':
            $id = intval($_POST['id'] ?? 0);
            if(!$id) jout(400,'缺少ID');
            $save = [];
            foreach(['name','tag','version','url','update_notes','min_sdk','max_sdk','sort'] as $f){
                if(isset($_POST[$f])) $save[$f] = $_POST[$f];
            }
            if(isset($_POST['state'])) $save['state'] = $_POST['state']=='y' ? 'y' : 'n';
            if(isset($_POST['is_tv'])) $save['is_tv'] = intval($_POST['is_tv']) ? '1' : '0';
            if(isset($_POST['is_phone'])) $save['is_phone'] = intval($_POST['is_phone']) ? '1' : '0';
            if(isset($_POST['compel'])) $save['compel'] = intval($_POST['compel']) ? '1' : '0';
            Db::table('app_version')->where(['id'=>$id,'appid'=>$appid])->update($save);
            jout(200,'更新成功');

        case 'delete':
            $id = intval($_REQUEST['id'] ?? 0);
            if(!$id) jout(400,'缺少ID');
            Db::table('app_version')->where(['id'=>$id,'appid'=>$appid])->delete();
            jout(200,'删除成功');

        case 'toggle':
            $id = intval($_POST['id'] ?? 0);
            if(!$id) jout(400,'缺少ID');
            $row = Db::table('app_version')->where(['id'=>$id,'appid'=>$appid])->find();
            if(!$row) jout(404,'记录不存在');
            $ns = $row['state']=='y' ? 'n' : 'y';
            Db::table('app_version')->where(['id'=>$id])->update(['state'=>$ns]);
            jout(200,'ok',['state'=>$ns]);

        default:
            jout(400,'未知操作');
    }
} catch (Exception $e) {
    jout(500, $e->getMessage());
}