"""D4.5/D4.6: HTML5 / CSS3 chapters. Source: runoob HTML5/CSS3 tutorials."""
import sys
sys.path.insert(0, 'tools')
from gen_domain_expand import build_package, c1, c2, c3, write

DOMAIN = 'D4 前端开发'

HTML5 = [
    ('HTML5 语义化标签', 'Use semantic elements for structure', 3, [
        c1('<article> 标签的语义是？', ['页面侧边栏', '独立完整的内容块', '导航链接', '页脚版权'], [1],
           'article 表示可独立分发的内容（博客文章、评论）；section 是文档分节，nav 是导航。'),
        c3('使用语义化标签有助于 SEO 和无障碍访问。', True,
           '搜索引擎和读屏器能更好理解页面结构。'),
    ]),
    ('HTML5 表单增强', 'Leverage new input types and validation', 3, [
        c1('input type="email" 的原生优势是？', ['加密传输', '自动格式校验并弹出邮箱键盘', '自动发送', '去重'], [1],
           '移动端会弹出邮箱键盘，浏览器会做基本格式校验。'),
        c3('required 属性可以标记表单字段为必填。', True,
           '浏览器会在提交前校验，无需 JS。'),
    ]),
    ('Web Storage', 'Distinguish localStorage from sessionStorage', 3, [
        c1('localStorage 和 sessionStorage 的主要区别是？', ['存储大小不同', 'localStorage 持久保存，sessionStorage 关闭标签页即清除', '格式不同', '加密方式不同'], [1],
           '两者都存 5-10MB 纯文本；localStorage 跨会话持久，sessionStorage 仅限当前标签页。'),
        c3('Web Storage 只能存字符串，对象需要 JSON.stringify。', True,
           '存对象时用 JSON.stringify，取时 JSON.parse。'),
    ]),
    ('Canvas 绘图', 'Draw graphics with Canvas API', 3, [
        c1('Canvas 的坐标原点在？', ['左下角', '左上角', '右上角', '中心'], [1],
           'Canvas 坐标原点在左上角，x 向右增长，y 向下增长。'),
        c3('Canvas 的内容不会被搜索引擎索引。', True,
           'Canvas 是位图渲染，非 DOM 文本，不利于 SEO。'),
    ]),
    ('HTML5 音视频', 'Embed media with video/audio elements', 3, [
        c1('<video> 标签的 controls 属性作用是？', ['自动播放', '显示播放控制条', '循环播放', '静音'], [1],
           'controls 显示原生播放控件；autoplay 自动播放（多数浏览器需 muted）。'),
        c3('浏览器原生支持的视频格式包括 MP4、WebM、OGG。', True,
           'MP4（H.264）兼容最广，WebM（VP9）开源免专利。'),
    ]),
    ('地理定位 API', 'Access user location with Geolocation', 3, [
        c1('navigator.geolocation.getCurrentPosition 的权限模型是？', ['自动获取', '首次调用时弹窗请求用户授权', '不需要授权', '仅 HTTPS 下自动获取'], [1],
           '浏览器会在首次调用时弹权限弹窗，用户可拒绝。'),
        c3('HTTPS 是使用 Geolocation API 的前提条件。', True,
           '现代浏览器要求安全上下文（HTTPS 或 localhost）。'),
    ]),
    ('拖放 API', 'Implement drag and drop', 3, [
        c1('实现 HTML5 拖放需要在拖拽元素上设置什么？', ['draggable="true"', 'draggable="false"', 'drag="on"', '不需要设置'], [0],
           'draggable=true 使元素可拖拽，再监听 dragstart/dragover/drop 事件。'),
        c3('dragover 事件中必须 preventDefault 才能允许放置。', True,
           '默认行为会阻止 drop 事件触发。'),
    ]),
    ('Web Workers', 'Run scripts in background threads', 3, [
        c1('Web Worker 的限制是？', ['不能计算', '不能直接操作 DOM', '不能发网络请求', '不能用 setTimeout'], [1],
           'Worker 在独立线程运行，无法访问 DOM/window 对象，通过 postMessage 通信。'),
        c3('SharedWorker 可以被多个浏览器标签页共享。', True,
           '普通 Worker 仅限创建它的页面；SharedWorker 跨标签共享。'),
    ]),
    ('离线应用', 'Build offline-capable apps', 3, [
        c1('Service Worker 的核心能力是？', ['服务端渲染', '拦截网络请求并缓存资源', '数据库操作', '加密通信'], [1],
           'SW 是运行在浏览器后台的代理脚本，可拦截 fetch 请求、管理缓存、推送通知。'),
        c3('navigator.onLine 可以检测浏览器是否在线。', True,
           '但它是近似值，实际网络可达性可能不同。'),
    ]),
    ('HTML5 离线存储', 'Use application cache and IndexedDB', 3, [
        c1('IndexedDB 相比 localStorage 的主要优势是？', ['更简单', '支持存储结构化对象并建索引，容量更大', '跨域共享', '自动同步'], [1],
           'IndexedDB 是 NoSQL 数据库，支持事务、索引、大容量存储。'),
        c3('localStorage 适合存简单键值对，IndexedDB 适合存复杂结构化数据。', True,
           '按数据规模和查询需求选择。'),
    ]),
    ('响应式图片', 'Serve images responsively', 3, [
        c1('<img srcset> 的作用是？', ['图片轮播', '根据屏幕分辨率/宽度加载不同尺寸图片', '图片压缩', '懒加载'], [1],
           'srcset + sizes 让浏览器选择最合适的图片资源。'),
        c3('使用 srcset 可以在 Retina 屏上加载高分辨率图片而不浪费低分屏流量。', True,
           '浏览器按 DPR 和视口宽度自动选择。'),
    ]),
    ('HTML5 可访问性', 'Improve accessibility with ARIA', 3, [
        c1('aria-label 属性的作用是？', ['设置可见文本', '为屏幕阅读器提供不可见的标签', '设置样式', '设置工具提示'], [1],
           'aria-label 为元素提供无障碍名称，不影响可见 UI。'),
        c3('role="button" 可以让 div 具有按钮语义。', True,
           '还需配合 tabindex 和键盘事件才完整可用。'),
    ]),
    ('HTML5 剪贴板 API', 'Access clipboard programmatically', 3, [
        c1('navigator.clipboard.writeText 的安全限制是？', ['无限制', '需要 HTTPS 和用户授权', '仅限 localhost', '需要插件'], [1],
           '需要安全上下文 + 用户手势触发，防止恶意页面静默读写剪贴板。'),
        c3('Clipboard API 可以读取剪贴板中的图片数据。', True,
           'read() 方法返回 ClipboardItem，支持多种 MIME 类型。'),
    ]),
]

CSS3 = [
    ('CSS3 Flexbox', 'Lay out items along a single axis', 3, [
        c1('Flexbox 中 justify-content 的作用是？', ['交叉轴对齐', '主轴对齐', '换行控制', '排序'], [1],
           'justify-content 控制主轴（水平）分布；align-items 控制交叉轴（垂直）对齐。'),
        c3('flex: 1 等价于 flex-grow:1, flex-shrink:1, flex-basis:0。', True,
           '这是最常用的弹性简写。'),
    ]),
    ('CSS3 Grid', 'Create two-dimensional layouts', 3, [
        c1('CSS Grid 的核心特性是？', ['单行布局', '二维网格布局（行和列同时控制）', '浮动清除', '动画'], [1],
           'Grid 同时控制行和列，适合复杂页面布局。'),
        c3('grid-template-columns: repeat(3, 1fr) 创建三等分列。', True,
           '1fr 表示弹性分数单位。'),
    ]),
    ('CSS3 动画', 'Animate with keyframes and transitions', 3, [
        c1('@keyframes 动画比 transition 的优势是？', ['更简单', '可定义多步复杂动画', '性能更好', '兼容性更好'], [1],
           'transition 是两状态过渡；@keyframes 可定义多关键帧的复杂动画。'),
        c3('CSS 动画默认由 GPU 加速（使用 transform 和 opacity）。', True,
           'transform 和 opacity 不触发重排/重绘，性能最优。'),
    ]),
    ('CSS3 过渡', 'Smooth state changes with transitions', 3, [
        c1('transition 的必要条件是？', ['初始样式 + 触发变化', '只需 CSS', '需要 JS', '需要 @keyframes'], [0],
           'transition 需要两个状态之间的变化（如 :hover）才会触发。'),
        c3('transition 可以同时过渡多个属性，用逗号分隔。', True,
           '如 transition: color 0.3s, transform 0.2s。'),
    ]),
    ('媒体查询', 'Adapt styles to screen characteristics', 3, [
        c1('max-width 媒体查询常用于？', ['桌面端适配', '移动优先设计', '打印样式', '高分屏'], [1],
           '移动优先：基础样式面向小屏，用 min-width 逐步增强。'),
        c3('可以在一个 media 规则中用 and 组合多个条件。', True,
           '如 @media (min-width: 768px) and (orientation: landscape)。'),
    ]),
    ('CSS3 自定义属性', 'Use CSS variables for theming', 3, [
        c1('CSS 自定义属性（--var）的定义范围是？', ['全局不可变', '可在任意选择器中定义并级联使用', '仅 :root', '仅内联'], [1],
           '自定义属性可在任意选择器定义，按 CSS 级联规则继承和覆盖。'),
        c3('var() 函数可以提供默认值：var(--color, red)。', True,
           '当 --color 未定义时使用 red。'),
    ]),
    ('CSS3 变换', 'Transform elements with translate/rotate/scale', 3, [
        c1('transform: rotate(45deg) 旋转的是？', ['元素内容', '元素围绕中心点旋转', '整个页面', '字体'], [1],
           'transform-origin 控制旋转中心点（默认 50% 50%）。'),
        c3('transform 不影响文档流，元素旋转后位置不改变。', True,
           'transform 是视觉变换，不触发重排。'),
    ]),
    ('CSS3 伪类与伪元素', 'Style element states and parts', 3, [
        c1(':nth-child(2n) 选中的是？', ['第 2 个', '所有偶数子元素', '所有奇数', '最后一个'], [1],
           ':nth-child(n) 按位置选中，2n 是偶数，2n+1 是奇数。'),
        c3('::before 和 ::after 必须设置 content 属性才能显示。', True,
           'content 可为空字符串 ""，但必须存在。'),
    ]),
    ('CSS3 字体与文本', 'Control typography with modern CSS', 3, [
        c1('font-display: swap 的作用是？', ['等待字体加载完再显示', '先用后备字体渲染加载完替换', '禁用字体', '压缩字体'], [1],
           'swap 保证内容始终可见（FOUT），避免文字不可见。'),
        c3('text-overflow: ellipsis 需要配合 overflow: hidden 和 white-space: nowrap。', True,
           '三个属性缺一不可。'),
    ]),
    ('CSS3 阴影与渐变', 'Add shadows and gradients', 3, [
        c1('box-shadow 的第四个参数（spread）的作用是？', ['模糊半径', '阴影扩展/收缩', 'X 偏移', '颜色'], [1],
           'spread 正值扩大阴影，负值收缩。inset 创建内阴影。'),
        c3('linear-gradient 可以定义多个颜色停靠点。', True,
           '如 linear-gradient(to right, red, yellow, green)。'),
    ]),
]

PKG = build_package('D4-html-css-v2', DOMAIN, [(5, HTML5), (6, CSS3)])
write(PKG, 'D4-html-css-v2.json')
