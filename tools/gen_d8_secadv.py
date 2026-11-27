"""D8.5: Web security advanced. Source: runoob security + OWASP."""
import sys
sys.path.insert(0, 'tools')
from gen_domain_expand import build_package, c1, c2, c3, write

DOMAIN = 'D8 安全与合规'

SEC = [
    ('XSS 跨站脚本', 'Prevent cross-site scripting attacks', 3, [
        c1('存储型 XSS 的特点是？', ['只影响一次请求', '恶意脚本存入数据库，每次访问都触发', '需要社交工程', '只在 IE 生效'], [1],
           '攻击者将脚本存入服务器（如评论区），所有访问者都会执行。危害最大。'),
        c3('输出编码（HTML entity encode）是防 XSS 的最基础手段。', True,
           '将 < > " 等转义为 HTML 实体，防止注入脚本。'),
    ]),
    ('CSRF 跨站请求伪造', 'Prevent cross-site request forgery', 3, [
        c1('CSRF 攻击利用的是什么？', ['SQL 注入', '用户已登录的 Cookie 自动携带', '密码泄露', 'XSS 漏洞'], [1],
           '攻击者诱导已登录用户访问恶意页面，浏览器自动带 Cookie 发起伪造请求。'),
        c3('同步令牌（CSRF Token）可以有效防御 CSRF。', True,
           '服务端生成随机 Token 存入表单/请求头，验证一致性。'),
    ]),
    ('SQL 注入防护', 'Prevent SQL injection', 3, [
        c1('防 SQL 注入的最可靠方式是？', ['过滤关键字', '参数化查询（预编译语句）', '转义单引号', '限制输入长度'], [1],
           '预编译语句将 SQL 结构和数据分离，从根本上消除注入。'),
        c3('WAF（Web 应用防火墙）可以替代代码层的 SQL 注入防护。', False,
           'WAF 是辅助手段，代码层参数化才是根本解法。'),
    ]),
    ('认证安全', 'Implement secure authentication', 3, [
        c1('JWT Token 存储在前端的最佳位置是？', ['localStorage', 'HttpOnly Cookie', 'URL 参数', '全局变量'], [1],
           'HttpOnly Cookie 对 JS 不可见，防止 XSS 窃取 Token。'),
        c3('多因素认证（MFA）可以显著降低账号被盗风险。', True,
           '密码 + 短信/认证器 App 的双因素。'),
    ]),
    ('API 安全', 'Secure API endpoints', 3, [
        c1('API 限流（Rate Limiting）的主要目的是？', ['提高性能', '防止滥用和暴力破解', '数据压缩', '缓存'], [1],
           '限制单个用户/IP 的请求频率，防止 DDoS、暴力破解、爬虫。'),
        c3('API 应该对每个端点都做权限校验，不能只在入口做一次。', True,
           '每个接口独立验证，防止越权访问。'),
    ]),
    ('HTTPS 与 TLS', 'Understand transport security', 3, [
        c1('TLS 握手的主要目的是？', ['压缩数据', '协商加密算法并验证服务器身份', '加速传输', '路由选择'], [1],
           '证书验证 + 密钥协商 + 算法协商，建立安全通道。'),
        c3('HSTS 头让浏览器后续强制使用 HTTPS 访问该域。', True,
           '防止降级攻击，但首次访问仍需正确配置。'),
    ]),
    ('文件上传安全', 'Secure file upload endpoints', 3, [
        c1('文件上传最危险的做法是？', ['限制文件大小', '用用户提供的文件名直接落盘到可执行目录', '校验扩展名', '重命名文件'], [1],
           '应重命名、校验真实类型、存放于不可执行路径。'),
        c3('只校验扩展名就能完全防止恶意文件上传。', False,
           '扩展名可伪造，需校验文件魔数。'),
    ]),
    ('敏感数据保护', 'Protect sensitive information', 3, [
        c1('日志中不应记录的信息是？', ['请求耗时', '用户密码和完整身份证号', '错误堆栈', '链路 ID'], [1],
           '敏感信息入日志等于复制到另一个系统，扩大泄露面。'),
        c3('数据脱敏应在日志写入前处理，而不是在展示时处理。', True,
           '源头脱敏防止敏感数据进入日志存储。'),
    ]),
    ('安全响应头', 'Configure security headers', 3, [
        c1('X-Content-Type-Options: nosniff 的作用是？', ['禁止缓存', '防止浏览器猜测 Content-Type', '启用 CORS', '加密传输'], [1],
           '强制按声明的 Content-Type 处理，防止 MIME 嗅探攻击。'),
        c3('Content-Security-Policy 可以限制页面可加载的脚本来源。', True,
           'CSP 白名单机制，显著降低 XSS 风险。'),
    ]),
    ('密码存储安全', 'Hash passwords securely', 3, [
        c1('用户密码应该使用什么算法存储？', ['MD5', 'SHA-256', 'BCrypt/Argon2（慢哈希）', 'Base64'], [2],
           '慢哈希（BCrypt/Argon2/scrypt）提高离线爆破成本；加盐防止彩虹表。'),
        c3('为每个用户生成唯一的盐值并随密码哈希一起存储。', True,
           '盐值不需要保密，只需要唯一。'),
    ]),
    ('依赖安全', 'Manage dependency vulnerabilities', 3, [
        c1('依赖漏洞扫描工具（如 npm audit）的主要作用是？', ['检查代码风格', '发现已知的第三方库漏洞', '压缩代码', '性能分析'], [1],
           '比对 CVE 数据库，发现依赖中的已知安全漏洞。'),
        c3('锁定依赖版本可以防止被投毒的更新包自动引入。', True,
           'lockfile + 校验和是供应链安全的基础。'),
    ]),
]

PKG = build_package('D8-secadv-v2', DOMAIN, [(5, SEC)])
write(PKG, 'd8-secadv-v2.json')
