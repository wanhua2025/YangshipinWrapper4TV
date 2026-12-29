<?php
/*
 Name:客户端日志上传 API
 Version:1.0
*/

$uid = isset($_POST['uid']) ? purge($_POST['uid']) : '';
$token = isset($_POST['token']) ? purge($_POST['token']) : '';
$model = isset($_POST['model']) ? purge($_POST['model']) : '';
$android_ver = isset($_POST['android_ver']) ? purge($_POST['android_ver']) : '';
$auto_start = isset($_POST['auto_start']) ? intval($_POST['auto_start']) : 0;
$log = isset($_POST['log']) ? $_POST['log'] : '';

$uid = substr($uid, 0, 64);
$token = substr($token, 0, 128);
$model = substr($model, 0, 100);
$android_ver = substr($android_ver, 0, 50);
$log = substr($log, 0, 200000);

if($uid == '' && $token == ''){
    out(201,'缺少设备标识');
}

$user_id = 0;
if($token != ''){
    $u = Db::table('user_token')->where('token',$token)->find();
    if($u){
        $user_id = intval($u['uid']);
    }
}
if($user_id == 0 && $uid != ''){
    $u = Db::table('user_logon')->where('markcode',$uid)->order('id desc')->find();
    if($u) $user_id = intval($u['uid']);
}

$uploadDir = FCPATH . 'upload' . DIRECTORY_SEPARATOR . 'client_log' . DIRECTORY_SEPARATOR;
if(!is_dir($uploadDir)){
    @mkdir($uploadDir, 0755, true);
}
$fileName = '';
if(is_dir($uploadDir)){
    $safeModel = preg_replace('/[^a-zA-Z0-9_-]/', '_', $model);
    $fileName = date('Ymd_His') . '_' . substr(md5($uid), 0, 8) . '_' . $safeModel . '.log.txt';
    $fileName = substr($fileName, 0, 120);
    @file_put_contents($uploadDir . $fileName, $log);
}

$data = [
    'uid' => $user_id,
    'markcode' => $uid,
    'token' => $token,
    'model' => $model,
    'android_ver' => $android_ver,
    'auto_start' => $auto_start,
    'log_file' => $fileName,
    'log_size' => strlen($log),
    'time' => time()
];

$tableName = Db::table('client_log');
if(method_exists($tableName, 'insert')){
    $tableName->insert($data);
}else{
    $tableName->add($data);
}

out(200,'上传成功');