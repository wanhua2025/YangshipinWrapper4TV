<?php
/*
 Name:推送轮询 API
 Version:1.0
*/

$uid = isset($_POST['uid']) ? purge($_POST['uid']) : '';
$token = isset($_POST['token']) ? purge($_POST['token']) : '';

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

$resp = ['has_push' => false, 'push_type' => '', 'payload' => '', 'check_autostart' => false];

if($user_id > 0){
    $push = Db::table('user_push')->where('uid',$user_id)->where('status',0)->order('id desc')->find();
    if($push){
        $resp['has_push'] = true;
        $resp['push_type'] = $push['push_type'];
        $resp['payload'] = $push['payload'];
        if($push['check_autostart'] == 1){
            $resp['check_autostart'] = true;
        }
        Db::table('user_push')->where('id',$push['id'])->update(['status' => 1, 'sent_time' => time()]);
    }
}

out(200,'ok', $resp);