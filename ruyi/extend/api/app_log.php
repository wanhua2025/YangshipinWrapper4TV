<?php
/*
 Name:客户端日志上传 API
 Version:1.0
*/

if($act == 'app_log_upload'){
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
    $log = substr($log, 0, 50000);

    if($uid == '' && $token == ''){
        out(201,'缺少设备标识');
    }

    $user_id = 0;
    if($token != ''){
        $u = Db::table('user_token')->where('token',$token)->find();
        if(!$u){
            $u = Db::table('user_logon')->where('markcode',$uid)->order('id desc')->find();
            if($u) $user_id = intval($u['uid']);
        }else{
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
        'log_file' => isset($fileName) ? $fileName : '',
        'log_size' => strlen($log),
        'time' => time()
    ];
    Db::table('client_log')->insert($data);

    out(200,'上传成功', ['logid' => Db::table('client_log')->getLastInsID()]);
}

if($act == 'push_poll'){
    $uid = isset($_POST['uid']) ? purge($_POST['uid']) : (isset($_GET['uid']) ? purge($_GET['uid']) : '');
    $token = isset($_POST['token']) ? purge($_POST['token']) : (isset($_GET['token']) ? purge($_GET['token']) : '');
    $autostart_check = isset($_POST['autostart_check']) ? 1 : 0;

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
}

if($act == 'push_report_autostart'){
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
        Db::table('autostart_report')->insert($data);
    }

    out(200,'已记录');
}

out(201,'没有这个接口:'.$act);