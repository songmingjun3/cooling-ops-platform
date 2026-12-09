/* =====================================================================
   公共工具：请求封装、提示、确认弹窗、转义、传感器参数表
   供 dashboard.js / device.js / monitor.js / alarm.js / analysis.js 共用
   @author 王瑜琳
   ===================================================================== */
(function (global) {
    'use strict';

    function $(id) {
        return document.getElementById(id);
    }

    function escapeHtml(text) {
        if (text === null || text === undefined) {
            return '';
        }
        return String(text)
            .replace(/&/g, '&amp;')
            .replace(/</g, '&lt;')
            .replace(/>/g, '&gt;')
            .replace(/"/g, '&quot;');
    }

    function dash(value) {
        return value === null || value === undefined || value === '' ? '-' : value;
    }

    /** 补零，用于时间显示 */
    function pad2(num) {
        return num < 10 ? '0' + num : String(num);
    }

    /** 当前时间的 HH:mm:ss，用于页头「数据更新于」提示 */
    function timeNow() {
        var now = new Date();
        return pad2(now.getHours()) + ':' + pad2(now.getMinutes()) + ':' + pad2(now.getSeconds());
    }

    /**
     * 在页头标记数据最近一次刷新的时刻。
     * 页头不再展示设备概况数字，只保留这个全局状态提示。
     */
    function markUpdated() {
        var el = $('dataUpdated');
        if (el) {
            el.textContent = '数据更新于 ' + timeNow();
        }
    }

    /*
     * 轻提示：保存定时器句柄，连续调用时先清掉上一个。
     * 否则前一条的定时器会把后一条提前隐藏，看起来像提示闪一下就没了。
     */
    var toastTimer = null;

    function toast(message, type) {
        var el = $('toast');
        if (!el || !message) {
            return;
        }
        el.textContent = message;
        el.className = 'toast ' + (type || '');
        if (toastTimer) {
            clearTimeout(toastTimer);
        }
        toastTimer = setTimeout(function () {
            el.className = 'toast hidden';
            toastTimer = null;
        }, 2600);
    }

    var AUTH = '/api/auth/';
    var currentUser = null;
    var sessionVersion = 0;
    var csrfPromise = null;
    var ROLE_LABEL = {ADMIN: '管理员', OPERATOR: '操作人员', VIEWER: '普通人员'};

    function getUser() {
        return currentUser;
    }

    function canUseApp() {
        return !!(currentUser && currentUser.enabled && !currentUser.mustChangePassword);
    }

    function isAdmin() {
        return canUseApp() && currentUser.role === 'ADMIN';
    }

    function canCreateDevice() {
        return canUseApp() && (currentUser.role === 'ADMIN' || currentUser.role === 'OPERATOR');
    }

    function setUser(user) {
        currentUser = user;
        sessionVersion++;
        csrfPromise = null;
        if (!user) {
            $('appShell').classList.add('hidden');
            if (!$('confirmModal').classList.contains('hidden')) {
                $('confirmCancel').click();
            }
            document.querySelectorAll('.modal:not(.hidden)').forEach(closeModal);
            document.querySelectorAll('.tab-panel').forEach(function (panel) {
                panel.classList.add('hidden');
            });
            $('navAlarmBadge').classList.add('hidden');
            $('dataUpdated').textContent = '数据加载中…';
            clearTimeout(toastTimer);
            toastTimer = null;
            $('toast').className = 'toast hidden';
            $('toast').textContent = '';
            // 不跨会话保留账号相关的 DOM、密码输入与模块缓存。
            document.dispatchEvent(new CustomEvent('session:cleared'));
        }
        document.querySelectorAll('[data-admin-only]').forEach(function (el) {
            el.classList.toggle('hidden', !isAdmin());
        });
        document.querySelectorAll('[data-device-create]').forEach(function (el) {
            el.classList.toggle('hidden', !canCreateDevice());
        });
    }

    function staleRequest() {
        var err = new Error('');
        err.stale = true;
        return err;
    }

    function checkSession(version) {
        if (version !== sessionVersion) {
            throw staleRequest();
        }
    }

    /** 统一处理 Result、文件响应、会话失效和服务端权限错误。 */
    async function send(url, opts, version, binary) {
        checkSession(version);
        var resp;
        try {
            resp = await fetch(url, Object.assign({}, opts, {
                credentials: 'same-origin', mode: 'same-origin', cache: 'no-store'
            }));
        } catch (err) {
            checkSession(version);
            throw new Error('无法连接服务器，请检查网络后重试');
        }
        checkSession(version);
        if (resp.ok && binary) {
            var blob = await resp.blob();
            checkSession(version);
            return {blob: blob, disposition: resp.headers.get('Content-Disposition') || ''};
        }
        var body = await resp.json().catch(function () { return null; });
        checkSession(version);
        if (resp.ok && body && body.code === 0) {
            return body.data;
        }
        var status = resp.ok && body ? Number(body.code) : resp.status;
        if (status === 401 && currentUser && url !== AUTH + 'login') {
            document.dispatchEvent(new CustomEvent('session:expired'));
            throw staleRequest();
        }
        var fallback = status === 403 ? '没有权限执行该操作' : '请求失败：HTTP ' + resp.status;
        var error = new Error(body && body.message ? body.message : fallback);
        error.status = status;
        throw error;
    }

    function getCsrf() {
        if (!csrfPromise) {
            var pending = send(AUTH + 'csrf', {}, sessionVersion, false).then(function (data) {
                if (!data || !data.headerName || !data.token) {
                    throw new Error('无法获取安全令牌，请重试');
                }
                return data;
            }).catch(function (err) {
                if (csrfPromise === pending) {
                    csrfPromise = null;
                }
                throw err;
            });
            csrfPromise = pending;
        }
        return csrfPromise;
    }

    async function request(url, options, binary) {
        var version = sessionVersion;
        if (!url.startsWith(AUTH) && !canUseApp()) {
            throw staleRequest();
        }
        var opts = Object.assign({}, options);
        opts.headers = new Headers(opts.headers);
        if (opts.body) {
            opts.headers.set('Content-Type', 'application/json');
        }
        var method = (opts.method || 'GET').toUpperCase();
        var csrf = null;
        try {
            if (!['GET', 'HEAD', 'OPTIONS'].includes(method)) {
                csrf = getCsrf();
                var token = await csrf;
                opts.headers.set(token.headerName, token.token);
            }
            return await send(url, opts, version, binary);
        } catch (err) {
            // 不自动重放写操作；令牌可能失效，下次操作重新取令牌。
            if (err.status === 403 && csrf && csrfPromise === csrf) {
                csrfPromise = null;
            }
            throw err;
        }
    }

    async function download(url, fallbackName) {
        var file = await request(url, {}, true);
        var match = /filename\s*=\s*(?:"([^"]+)"|([^;\s]+))/i.exec(file.disposition);
        var objectUrl = URL.createObjectURL(file.blob);
        var link = document.createElement('a');
        link.href = objectUrl;
        link.download = match ? (match[1] || match[2]) : fallbackName;
        document.body.appendChild(link);
        link.click();
        link.remove();
        setTimeout(function () { URL.revokeObjectURL(objectUrl); }, 1000);
    }

    function formMessage(id, message) {
        $(id).textContent = message || '';
        $(id).classList.toggle('hidden', !message);
    }

    /**
     * 二次确认弹窗，返回 Promise<boolean>。
     *
     * <p>替代原生 window.confirm：原生弹窗样式无法与页面统一，
     * 且会阻塞渲染线程，自动化测试也难以稳定驱动。</p>
     *
     * @param {string} message 提示正文
     * @param {Object} [options] 可选配置：title / okText / okStyle
     * @return {Promise<boolean>} 点击「确定」为 true
     */
    function confirmDialog(message, options) {
        var config = options || {};
        return new Promise(function (resolve) {
            var modal = $('confirmModal');
            var okBtn = $('confirmOk');
            var cancelBtn = $('confirmCancel');
            var closeBtn = $('confirmClose');
            if (!modal || !okBtn || !cancelBtn || !closeBtn) {
                // 兜底：页面缺失弹窗节点时退回原生确认
                resolve(global.confirm(message));
                return;
            }

            $('confirmText').textContent = message;
            $('confirmTitle').textContent = config.title || '操作确认';
            okBtn.textContent = config.okText || '确定';
            okBtn.className = 'btn ' + (config.okStyle || 'btn-danger');
            modal.classList.remove('hidden');
            okBtn.focus();

            function finish(result) {
                modal.classList.add('hidden');
                okBtn.removeEventListener('click', onOk);
                cancelBtn.removeEventListener('click', onCancel);
                closeBtn.removeEventListener('click', onCancel);
                document.removeEventListener('keydown', onKey);
                resolve(result);
            }

            function onOk() {
                finish(true);
            }

            function onCancel() {
                finish(false);
            }

            function onKey(e) {
                if (e.key === 'Escape') {
                    finish(false);
                } else if (e.key === 'Enter') {
                    finish(true);
                }
            }

            okBtn.addEventListener('click', onOk);
            cancelBtn.addEventListener('click', onCancel);
            closeBtn.addEventListener('click', onCancel);
            document.addEventListener('keydown', onKey);
        });
    }

    /** 各设备类型参与采集的传感器参数（与后端 SensorCatalog 保持一致） */
    var SENSOR_OPTIONS = {
        CHILLER: [
            {key: 'chilledWaterSupplyTemp', label: '冷冻水供水温度'},
            {key: 'chilledWaterReturnTemp', label: '冷冻水回水温度'}
        ],
        COOLING_TOWER: [
            {key: 'waterFlowRate', label: '水流量'},
            {key: 'ambientTemp', label: '环境温度'},
            {key: 'outletTemp', label: '出水温度'}
        ],
        PUMP: [
            {key: 'flowRate', label: '当前流量'}
        ],
        COOLING_UNIT: [
            {key: 'supplyTemp', label: '送风温度'},
            {key: 'returnTemp', label: '回风温度'}
        ]
    };

    var TYPE_LABEL = {
        CHILLER: '冷水机组',
        COOLING_TOWER: '冷却塔',
        PUMP: '水泵',
        COOLING_UNIT: '精密空调'
    };

    var STATUS_LABEL = {
        RUNNING: '运行中',
        STOPPED: '已停机',
        FAULT: '故障',
        MAINTENANCE: '维护中',
        OFFLINE: '离线'
    };

    /**
     * 刷新左侧导航上的未处理告警计数。
     * 属于装饰性提示，请求失败时保持原样，不打扰用户。
     */
    function refreshAlarmBadge() {
        return request('/api/statistics/overview').then(function (stat) {
            var badge = $('navAlarmBadge');
            if (!badge) {
                return null;
            }
            var count = stat.unhandledAlarms || 0;
            badge.textContent = count > 99 ? '99+' : String(count);
            badge.classList.toggle('hidden', count === 0);
            return null;
        }).catch(function () {
            return null;
        });
    }

    /**
     * 数据发生变更后的统一广播：刷新角标、页头时间，并通知各模块自行刷新。
     * 新增/删除设备、启停、采集、处理告警后都应调用，避免各页面数据不同步。
     */
    function notifyChange() {
        if (!canUseApp()) {
            return;
        }
        markUpdated();
        refreshAlarmBadge();
        document.dispatchEvent(new CustomEvent('data:changed'));
    }

    global.App = {
        $: $,
        escapeHtml: escapeHtml,
        dash: dash,
        timeNow: timeNow,
        markUpdated: markUpdated,
        toast: toast,
        confirm: confirmDialog,
        request: request,
        download: download,
        getCsrf: getCsrf,
        getUser: getUser,
        setUser: setUser,
        canUseApp: canUseApp,
        isAdmin: isAdmin,
        canCreateDevice: canCreateDevice,
        closeModal: closeModal,
        formMessage: formMessage,
        refreshAlarmBadge: refreshAlarmBadge,
        notifyChange: notifyChange,
        SENSOR_OPTIONS: SENSOR_OPTIONS,
        TYPE_LABEL: TYPE_LABEL,
        STATUS_LABEL: STATUS_LABEL,
        ROLE_LABEL: ROLE_LABEL
    };

    /* ---------------- 页签切换 ---------------- */

    /** 记住上次浏览的页签，刷新后回到原位置 */
    var TAB_STORAGE_KEY = 'cooling.activeTab';
    var TAB_NAMES = ['dashboard', 'device', 'monitor', 'alarm', 'analysis', 'users'];

    /**
     * 从地址栏读取页签，支持把某个页面作为链接直接分享。
     *
     * @return {string|null} 合法页签名，否则 null
     */
    function tabFromUrl() {
        var match = /[?&]tab=([a-z]+)/.exec(window.location.search);
        var name = match ? match[1] : null;
        return TAB_NAMES.indexOf(name) >= 0 ? name : null;
    }

    /**
     * 激活指定页签：切换高亮、显隐面板、同步顶部标题、广播 tab:shown。
     *
     * @param {HTMLElement} tab 目标页签按钮
     */
    function activateTab(tab) {
        if (!tab || !canUseApp() || tab.classList.contains('hidden')) {
            return;
        }
        var tabs = document.querySelectorAll('.tab');
        Array.prototype.forEach.call(tabs, function (item) {
            item.classList.toggle('active', item === tab);
            if (item === tab) {
                item.setAttribute('aria-current', 'page');
            } else {
                item.removeAttribute('aria-current');
            }
        });

        var name = tab.getAttribute('data-tab');
        Array.prototype.forEach.call(document.querySelectorAll('.tab-panel'), function (panel) {
            panel.classList.toggle('hidden', panel.id !== 'tab-' + name);
        });

        var title = $('pageTitle');
        var sub = $('pageSub');
        if (title && tab.getAttribute('data-title')) {
            title.textContent = tab.getAttribute('data-title');
        }
        if (sub && tab.getAttribute('data-sub')) {
            sub.textContent = tab.getAttribute('data-sub');
        }

        try {
            window.localStorage.setItem(TAB_STORAGE_KEY, name);
        } catch (err) {
            // 隐私模式下 localStorage 不可写，忽略即可
        }

        document.dispatchEvent(new CustomEvent('tab:shown', {detail: name}));
        window.scrollTo({top: 0, behavior: 'smooth'});
    }

    /**
     * 切换到指定页签，供总览页的指标卡、快捷链接调用。
     *
     * @param {string} name 页签名
     */
    function showTab(name) {
        if (TAB_NAMES.includes(name)) {
            activateTab(document.querySelector('.tab[data-tab="' + name + '"]'));
        }
    }

    /** 认证完成且无需改密后，才会恢复页签并请求业务数据。 */
    function loadApp() {
        var saved = tabFromUrl();
        if (!saved) {
            try {
                saved = window.localStorage.getItem(TAB_STORAGE_KEY);
            } catch (err) {
                saved = null;
            }
        }
        if (!TAB_NAMES.includes(saved) || (saved === 'users' && !isAdmin())) {
            saved = 'dashboard';
        }
        showTab(saved);
        refreshAlarmBadge();
    }

    /* ---------------- 全局弹窗行为 ---------------- */

    function closeModal(modal) {
        modal.classList.add('hidden');
        modal.dispatchEvent(new CustomEvent('modal:closed'));
    }

    /**
     * 弹窗关闭：遮罩点击与带 [data-close] 的按钮统一定义在公共层，
     * 各业务模块只管打开自己的弹窗。
     */
    function bindModals() {
        Array.prototype.forEach.call(document.querySelectorAll('[data-close]'), function (el) {
            el.addEventListener('click', function () {
                var id = el.getAttribute('data-close');
                if (id === 'confirmModal') {
                    return; // 确认弹窗由 confirmDialog 自行收尾，需先决议 Promise
                }
                var modal = $(id);
                if (modal) {
                    closeModal(modal);
                }
            });
        });
        Array.prototype.forEach.call(document.querySelectorAll('.modal'), function (modal) {
            modal.addEventListener('click', function (e) {
                if (e.target === modal && modal.id !== 'confirmModal') {
                    closeModal(modal);
                }
            });
        });
    }

    document.addEventListener('DOMContentLoaded', function () {
        var tabs = document.querySelectorAll('.tab');
        Array.prototype.forEach.call(tabs, function (tab) {
            tab.addEventListener('click', function () {
                activateTab(tab);
            });
        });

        bindModals();
    });

    global.App.showTab = showTab;
    global.App.load = loadApp;
})(window);
