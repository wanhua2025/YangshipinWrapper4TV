<?php
/*
 Name:版本通道管理 (后台/API通用)
 支持动态添�?删除 修改 版本通道
*/

	if(!isset($appid) || !$appid) out(100);
	
	$sub_act = isset($_GET['sub']) ? purge($_GET['sub'],true,false) : (isset($_POST['sub']) ? purge($_POST['sub'],true,false) : 'list');

	switch($sub_act){
		case 'list':
			$list = Db::table('app_version')
				->where(['appid' => $appid])
				->order('sort asc, id asc')
				->select();
			out(200,['list' => $list]);
			break;
			
		case 'add':
			$name = isset($_POST['name']) ? trim($_POST['name']) : '';
			$tag = isset($_POST['tag']) ? trim($_POST['tag']) : '';
			$version = isset($_POST['version']) ? trim($_POST['version']) : '1.0';
			$url = isset($_POST['url']) ? trim($_POST['url']) : '';
			$update_notes = isset($_POST['update_notes']) ? $_POST['update_notes'] : '';
			$min_sdk = isset($_POST['min_sdk']) ? intval($_POST['min_sdk']) : 0;
			$max_sdk = isset($_POST['max_sdk']) ? intval($_POST['max_sdk']) : 0;
			$is_tv = isset($_POST['is_tv']) ? intval($_POST['is_tv']) : 0;
			$is_phone = isset($_POST['is_phone']) ? intval($_POST['is_phone']) : 0;
			$compel = isset($_POST['compel']) ? intval($_POST['compel']) : 0;
			$sort = isset($_POST['sort']) ? intval($_POST['sort']) : 0;
			
			if(!$name || !$tag){
				out(400,'名称和标识不能为�?);
			}
			
			$exists = Db::table('app_version')->where(['appid' => $appid, 'tag' => $tag])->find();
			if($exists){
				out(400,'标识已存�?);
			}
			
			$result = Db::table('app_version')->insert([
				'appid' => $appid,
				'name' => $name,
				'tag' => $tag,
				'version' => $version,
				'url' => $url,
				'update_notes' => $update_notes,
				'min_sdk' => $min_sdk,
				'max_sdk' => $max_sdk,
				'is_tv' => $is_tv ? '1' : '0',
				'is_phone' => $is_phone ? '1' : '0',
				'state' => 'y',
				'compel' => $compel ? '1' : '0',
				'sort' => $sort,
				'createtime' => time()
			]);
			
			if($result){
				out(200,['id' => $result]);
			}else{
				out(500,'添加失败');
			}
			break;
			
		case 'update':
			$id = isset($_POST['id']) ? intval($_POST['id']) : 0;
			if(!$id) out(400,'缺少ID');
			
			$save_data = [];
			$fields = ['name','tag','version','url','update_notes','min_sdk','max_sdk','sort'];
			foreach($fields as $f){
				if(isset($_POST[$f])) $save_data[$f] = $_POST[$f];
			}
			if(isset($_POST['state'])) $save_data['state'] = $_POST['state'] == 'y' ? 'y' : 'n';
			if(isset($_POST['is_tv'])) $save_data['is_tv'] = intval($_POST['is_tv']) ? '1' : '0';
			if(isset($_POST['is_phone'])) $save_data['is_phone'] = intval($_POST['is_phone']) ? '1' : '0';
			if(isset($_POST['compel'])) $save_data['compel'] = intval($_POST['compel']) ? '1' : '0';
			
			$result = Db::table('app_version')->where(['id' => $id, 'appid' => $appid])->update($save_data);
			out(200,['affected' => $result]);
			break;
			
		case 'delete':
			$id = isset($_POST['id']) ? intval($_POST['id']) : (isset($_GET['id']) ? intval($_GET['id']) : 0);
			if(!$id) out(400,'缺少ID');
			
			$result = Db::table('app_version')->where(['id' => $id, 'appid' => $appid])->delete();
			out(200,['affected' => $result]);
			break;
			
		case 'toggle':
			$id = isset($_POST['id']) ? intval($_POST['id']) : 0;
			if(!$id) out(400,'缺少ID');
			
			$row = Db::table('app_version')->where(['id' => $id, 'appid' => $appid])->find();
			if(!$row) out(404,'记录不存�?);
			
			$new_state = $row['state'] == 'y' ? 'n' : 'y';
			Db::table('app_version')->where(['id' => $id])->update(['state' => $new_state]);
			out(200,['state' => $new_state]);
			break;
			
		default:
			out(400,'未知操作');
	}
?>