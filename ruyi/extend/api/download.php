<?php
if(!isset($DP)) $DP = 'yyys_';

$id = isset($_GET['id']) ? intval($_GET['id']) : 0;
$appid = isset($_GET['app']) ? intval($_GET['app']) : 0;
$file = isset($_GET['file']) ? trim($_GET['file']) : '';

$apkFile = null;

if($file !== ''){
    $safeFile = basename($file);
    $cand = FCPATH.'upload/apk/'.$safeFile;
    if(file_exists($cand) && is_file($cand) && substr($safeFile, -4) === '.apk'){
        $apkFile = $cand;
    }
}

if($apkFile === null && $id > 0){
    try{
        $v = Db::table('app_version')->where(['id'=>$id])->find();
        if($v && !empty($v['url'])){
            $vUrl = $v['url'];
            if(preg_match('#/upload/apk/([^/?&]+\.apk)#', $vUrl, $m)){
                $cand = FCPATH.'upload/apk/'.basename($m[1]);
                if(file_exists($cand) && is_file($cand)){
                    $apkFile = $cand;
                }
            }
        }
    }catch(Exception $e){}
}

if($apkFile === null && ($id > 0 || $appid > 0)){
    $realAppId = $appid > 0 ? $appid : $id;
    try{
        $appRow = Db::table('app')->where(['id'=>$realAppId])->find();
        if($appRow){
            $cand = FCPATH.'upload/apk/app_'.intval($appRow['id']).'.apk';
            if(file_exists($cand) && is_file($cand)) $apkFile = $cand;
            if($apkFile === null){
                $cand2 = FCPATH.'upload/apk/'.intval($appRow['id']).'.apk';
                if(file_exists($cand2) && is_file($cand2)) $apkFile = $cand2;
            }
        }
    }catch(Exception $e){}
}

if($apkFile === null){
    http_response_code(404);
    header('Content-Type: text/plain; charset=utf-8');
    echo "APK not found. id=$id app=$appid";
    exit;
}

clearstatcache(true, $apkFile);
$fileSize = filesize($apkFile);
if($fileSize <= 0){
    http_response_code(500);
    echo "APK empty";
    exit;
}

$fileName = basename($apkFile);
$ext = pathinfo($fileName, PATHINFO_EXTENSION);
if(strtolower($ext) !== 'apk') $fileName = preg_replace('/\.[^.]+$/', '', $fileName).'.apk';

header('Content-Type: application/vnd.android.package-archive');
header('Content-Disposition: attachment; filename="'.$fileName.'"');
header('Accept-Ranges: bytes');
header('X-Content-Type-Options: nosniff');
header('Cache-Control: no-store, no-cache, must-revalidate');

$range = isset($_SERVER['HTTP_RANGE']) ? trim($_SERVER['HTTP_RANGE']) : '';
if($range !== '' && preg_match('#^bytes=(\d+)-(\d*)$#', $range, $m)){
    $start = intval($m[1]);
    $end = $m[2] !== '' ? intval($m[2]) : $fileSize - 1;
    if($start >= $fileSize){
        http_response_code(416);
        header('Content-Range: bytes */'.$fileSize);
        exit;
    }
    if($end >= $fileSize) $end = $fileSize - 1;
    $length = $end - $start + 1;

    http_response_code(206);
    header('Content-Range: bytes '.$start.'-'.$end.'/'.$fileSize);
    header('Content-Length: '.$length);

    $fp = fopen($apkFile, 'rb');
    fseek($fp, $start);
    $sent = 0;
    $chunk = 1048576;
    while($sent < $length && !feof($fp)){
        $toRead = min($chunk, $length - $sent);
        $data = fread($fp, $toRead);
        if($data === false || strlen($data) === 0) break;
        echo $data;
        $sent += strlen($data);
        if(connection_aborted()) break;
    }
    fclose($fp);
}else{
    header('Content-Length: '.$fileSize);
    readfile($apkFile);
}
exit;