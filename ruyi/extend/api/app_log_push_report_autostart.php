<?php
/*
 Name:开机自启状态回传 API
 Version:1.0
*/

$uid = isset($_POST['uid']) ? purge($_POST['uid']) : '';
$token = isset($_POST['token']) ? purge($_POST['token']) : '';
$autostart_ok = isset($_POST['autostart_ok']) ? intval($_POST['autostart_ok']) : 0;
$model = isset($_POST['model']) ? purge($_POST['model']) : '';
$android_ver = isset($_POST['android_ver']) ? purge($_POST['android_ver']) : '';

$uid = substr($uid, 0, 64);
$token = substr($token, 0, 128);

if($uid == '' && $token == ''){
    out(201,'缺少设备标识');
}

$user_id = 0;
if($token != ''){
    $u = Db::table('user_token')->where('token',$token)->find();
    if($u) $user_id = intval($u['uid']);
}
if($user_id == 0 && $uid != ''){
    $u = Db::table('user_logon')->where('markcode',$uid)->order('id desc')->find();
    if($u) $user_id = intval($u['uid']);
}

if($user_id > 0){
    $data = [
        'uid' => $user_id,
        'markcode' => $uid,
        'token' => $token,
        'model' => substr($model, 0, 100),
        'android_ver' => substr($android_ver, 0, 50),
        'auto_start_ok' => $autostart_ok,
        'time' => time()
    ];
    Db::table('autostart_report')->add($data);
}

out(200,'已记录');