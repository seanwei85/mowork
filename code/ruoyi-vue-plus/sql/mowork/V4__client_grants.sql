-- Phase 1 1.3：给 pc / app 客户端补 grantType=dingtalk（钉钉免登）
UPDATE sys_client SET grant_type = CONCAT(grant_type, ',dingtalk') WHERE client_id = 'e5cd7e4891bf95d1d19206ce24a7b32e' AND grant_type NOT LIKE '%dingtalk%';
UPDATE sys_client SET grant_type = CONCAT(grant_type, ',dingtalk') WHERE client_id = '428a8310cd442757ae699df5d894f051' AND grant_type NOT LIKE '%dingtalk%';
