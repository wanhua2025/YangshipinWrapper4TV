-- ============================================================
-- 客户端日志 & 推送功能 数据库建表 SQL
-- 执行前请将 {$_PRE} 替换为您的表前缀
-- ============================================================

CREATE TABLE IF NOT EXISTS `{$_PRE}client_log` (
  `id` int(11) NOT NULL AUTO_INCREMENT,
  `uid` int(11) NOT NULL DEFAULT '0' COMMENT '用户ID',
  `markcode` varchar(64) NOT NULL DEFAULT '' COMMENT '设备标识',
  `token` varchar(128) NOT NULL DEFAULT '' COMMENT '登录token',
  `model` varchar(100) NOT NULL DEFAULT '' COMMENT '设备型号',
  `android_ver` varchar(50) NOT NULL DEFAULT '' COMMENT '安卓版本',
  `auto_start` tinyint(1) NOT NULL DEFAULT '0' COMMENT '客户端开机自启状态',
  `log_file` varchar(200) NOT NULL DEFAULT '' COMMENT '日志文件名',
  `log_size` int(11) NOT NULL DEFAULT '0' COMMENT '日志大小(bytes)',
  `time` int(11) NOT NULL DEFAULT '0' COMMENT '上传时间',
  PRIMARY KEY (`id`),
  KEY `idx_uid` (`uid`),
  KEY `idx_markcode` (`markcode`),
  KEY `idx_time` (`time`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='客户端上传日志表';

CREATE TABLE IF NOT EXISTS `{$_PRE}user_push` (
  `id` int(11) NOT NULL AUTO_INCREMENT,
  `uid` int(11) NOT NULL DEFAULT '0' COMMENT '用户ID',
  `push_type` varchar(30) NOT NULL DEFAULT 'version_update' COMMENT '推送类型',
  `payload` varchar(500) NOT NULL DEFAULT '' COMMENT '推送内容',
  `check_autostart` tinyint(1) NOT NULL DEFAULT '0' COMMENT '是否要求检查开机自启',
  `status` tinyint(1) NOT NULL DEFAULT '0' COMMENT '0=待发送 1=已发送 2=已过期',
  `created_by` int(11) NOT NULL DEFAULT '0' COMMENT '后台管理员ID',
  `sent_time` int(11) NOT NULL DEFAULT '0' COMMENT '下发时间',
  `time` int(11) NOT NULL DEFAULT '0' COMMENT '创建时间',
  PRIMARY KEY (`id`),
  KEY `idx_uid` (`uid`),
  KEY `idx_status` (`status`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='用户推送指令表';

CREATE TABLE IF NOT EXISTS `{$_PRE}autostart_report` (
  `id` int(11) NOT NULL AUTO_INCREMENT,
  `uid` int(11) NOT NULL DEFAULT '0' COMMENT '用户ID',
  `markcode` varchar(64) NOT NULL DEFAULT '' COMMENT '设备标识',
  `token` varchar(128) NOT NULL DEFAULT '' COMMENT '登录token',
  `model` varchar(100) NOT NULL DEFAULT '' COMMENT '设备型号',
  `android_ver` varchar(50) NOT NULL DEFAULT '' COMMENT '安卓版本',
  `auto_start_ok` tinyint(1) NOT NULL DEFAULT '0' COMMENT '开机自启是否生效',
  `time` int(11) NOT NULL DEFAULT '0' COMMENT '回传时间',
  PRIMARY KEY (`id`),
  KEY `idx_uid` (`uid`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='开机自启状态回传表';