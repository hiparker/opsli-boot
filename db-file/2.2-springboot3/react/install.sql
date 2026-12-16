-- MySQL 8.4，先安装原始 Form 模板。在同一连接中执行，出现错误应立即回滚
SET NAMES utf8mb4;
START TRANSACTION;
CREATE TEMPORARY TABLE opsli_react_seed (id BIGINT PRIMARY KEY, name VARCHAR(100) COLLATE utf8mb4_general_ci, page TEXT);
INSERT INTO opsli_react_seed VALUES
(2050101000000000100, 'ReactArcoDesign', 'import { ConfigProvider } from "@arco-design/web-react"
import { Crud } from "@opsli/business"
import { resource } from "./resource"

export default function Page() {
  return <ConfigProvider size="small"><Crud resource={resource} /></ConfigProvider>
}'),
(2050101000000000200, 'ReactAntDesign', 'import { ConfigProvider } from "antd"
import { Crud } from "@opsli/business"
import { resource } from "./resource"

export default function Page() {
  return <ConfigProvider componentSize="middle"><Crud resource={resource} /></ConfigProvider>
}');

-- 任一保留 ID 或名称已使用则跳过对应整套模板
DELETE s FROM opsli_react_seed s
WHERE EXISTS (SELECT 1 FROM gen_template t WHERE t.id=s.id OR t.temp_name=s.name)
   OR EXISTS (SELECT 1 FROM gen_template_detail d WHERE d.parent_id=s.id OR d.id BETWEEN s.id+1 AND s.id+10)
   OR (SELECT COUNT(*) FROM gen_template_detail WHERE parent_id=1398253704724828162 AND type='0') <> 8;

INSERT INTO gen_template (id,temp_name,table_type,remark,version,create_by,create_time,update_by,update_time)
SELECT s.id,s.name,'0','opsli-react-v1',1,t.create_by,NOW(),t.create_by,NOW()
FROM opsli_react_seed s JOIN gen_template t ON t.id=1398253704724828162;

INSERT INTO gen_template_detail (id,parent_id,type,path,file_name,file_content,ignore_file_name,version,create_by,create_time,update_by,update_time)
SELECT s.id+ROW_NUMBER() OVER (PARTITION BY s.id ORDER BY d.id),s.id,d.type,d.path,d.file_name,d.file_content,d.ignore_file_name,1,t.create_by,NOW(),t.create_by,NOW()
FROM opsli_react_seed s JOIN gen_template t ON t.id=s.id JOIN gen_template_detail d ON d.parent_id=1398253704724828162 AND d.type='0';

INSERT INTO gen_template_detail (id,parent_id,type,path,file_name,file_content,ignore_file_name,version,create_by,create_time,update_by,update_time)
SELECT s.id+f.n,s.id,'1','src/views/modules/${moduleName}/${subModuleName}', f.filename,
IF(f.n=9, 'import type { Resource } from "@opsli/business"

#(reactModel)
export const resource: Resource = #(reactResource)
',s.page),'0',1,t.create_by,NOW(),t.create_by,NOW()
FROM opsli_react_seed s JOIN gen_template t ON t.id=s.id
CROSS JOIN (SELECT 9 AS n, 'resource.ts' AS filename UNION ALL SELECT 10,'index.tsx') f;

SELECT id,name FROM opsli_react_seed;
DROP TEMPORARY TABLE opsli_react_seed;
COMMIT;
