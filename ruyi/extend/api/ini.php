<?php
/*
 Name:获取配置 (多版本增强版)
 Version:2.0
 支持动态多版本通道: 安卓4.4专版 手机专版 平板专版 等
 APP传 device特征 (sdk screen is_tv is_phone) 自动匹配最优版本
*/
	if(!isset($app_res) or !is_array($app_res))out(100);

	$device_sdk = isset($_GET['sdk']) ? intval($_GET['sdk']) : 0;
	$device_screen = isset($_GET['screen']) ? floatval($_GET['screen']) : 0;
	$is_tv = isset($_GET['tv']) ? intval($_GET['tv']) : 0;
	$is_phone = isset($_GET['phone']) ? intval($_GET['phone']) : 0;
	$channel_tag = isset($_GET['channel']) ? trim($_GET['channel']) : '';

	$analysis_set = Db::table("analysis_set")->where(["id" => 1])->find();

	$versions_list = [];
	$matched_version = null;
	
	if(Db::table('app_version')->count() > 0){
		$versions = Db::table('app_version')
			->where(['appid' => $appid, 'state' => 'y'])
			->order('sort asc, id asc')
			->select();
		
		$baseHost = $_SERVER['REQUEST_SCHEME'].'://'.$_SERVER['HTTP_HOST'];
		foreach($versions as $v){
			$item = [
				'tag' => $v['tag'],
				'name' => $v['name'],
				'version' => $v['version'],
				'url' => '',
				'update_notes' => $v['update_notes'],
				'compel' => $v['compel'],
				'min_sdk' => $v['min_sdk'],
				'max_sdk' => $v['max_sdk'],
			];

			$vUrl = isset($v['url']) ? trim($v['url']) : '';
			$vDlType = isset($v['downloadtype']) ? trim($v['downloadtype']) : '0';

			if($vDlType == '0' && $vUrl !== ''){
				$item['url'] = $vUrl;
			}else{
				$item['url'] = $baseHost . "/api.php?act=download&id=" . intval($v['id']);
			}

			$versions_list[] = $item;

			if($matched_version === null){
				$ok = true;
				if($device_sdk > 0 && $v['min_sdk'] > 0 && $device_sdk < $v['min_sdk']) $ok = false;
				if($device_sdk > 0 && $v['max_sdk'] > 0 && $device_sdk > $v['max_sdk']) $ok = false;
				if($is_tv && $v['is_phone'] == '1') $ok = false;
				if($is_phone && $v['is_tv'] == '1') $ok = false;
				if($channel_tag && $v['tag'] === $channel_tag) $ok = true;

				if($ok){
					$matched_version = $item;
				}
			}
		}
	}

	if($matched_version === null){
		$app_bb = $app_res['android_bb'];
		$app_nshow = $app_res['android_show'];
		$fallbackUrl = isset($app_res['android_url']) ? trim($app_res['android_url']) : '';
		$fallbackDlType = isset($app_res['downloadtype1']) ? intval($app_res['downloadtype1']) : 0;
		if ($fallbackDlType == 0 && $fallbackUrl !== '') {
			$app_nurl = $fallbackUrl;
		} else {
			$app_nurl = $_SERVER['REQUEST_SCHEME'].'://'.$_SERVER['HTTP_HOST']."/api.php?act=download&app=".intval($app_res['id']);
		}
		$ini_data = [
			'app_bb' => $app_bb,
			'app_nshow' => $app_nshow,
			'app_nurl' => $app_nurl,
			'compel' => isset($analysis_set['Force_Upgrade']) ? $analysis_set['Force_Upgrade'] : '0',
			'versions' => $versions_list,
			'matched_channel' => 'default'
		];
	} else {
		$ini_data = [
			'app_bb' => $matched_version['version'],
			'app_nshow' => $matched_version['update_notes'],
			'app_nurl' => $matched_version['url'],
			'compel' => $matched_version['compel'],
			'versions' => $versions_list,
			'matched_channel' => $matched_version['tag']
		];
	}

	$app_exten = [];
	$app_exten_res = Db::table('app_exten')->where('appid',$appid)->order('id desc')->select();
	foreach ($app_exten_res as $k => $v){
		$rows = $app_exten_res[$k];
		$app_exten = array_merge($app_exten,[$rows['name']=>$rows['data']]);
	}
	if(count($app_exten) > 0){
		$ini_data = array_merge($ini_data,['exten'=>$app_exten]);
	}

	if(isset($pay_ini) && is_array($pay_ini)){
		$ini_data = array_merge($ini_data,['pay'=>$pay_ini]);
	}

	out(200,$ini_data);
?>