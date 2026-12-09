/* =====================================================================
   运行监控模块（MM-01 ~ MM-05）
   @author 王瑜琳
   ===================================================================== */
(function () {
    'use strict';

    var App = window.App;
    var request = App.request;
    var escapeHtml = App.escapeHtml;
    var toast = App.toast;

    var state = {
        deviceType: 'CHILLER'
    };
    var loadSeq = 0;

    /* 采集周期配置：saved 为服务端当前生效值，min/max 由后端下发，前端不硬编码范围 */
    var acq = {saved: 3, min: 1, max: 300};
    var acqLoaded = false;

    function acqMessage(message, type) {
        var el = App.$('acqMessage');
        el.textContent = message || '';
        el.className = message
            ? (type === 'success' ? 'form-success' : 'form-error')
            : 'form-error hidden';
    }

    /** 把服务端配置渲染到输入框、页头徽标与各处提示文案 */
    function applyAcq(cfg) {
        acq.saved = cfg.intervalSeconds;
        acq.min = cfg.minSeconds;
        acq.max = cfg.maxSeconds;
        var input = App.$('acqInterval');
        input.min = cfg.minSeconds;
        input.max = cfg.maxSeconds;
        input.value = cfg.intervalSeconds;
        input.disabled = !App.isAdmin();
        App.$('acqCurrent').textContent = '当前生效 ' + cfg.intervalSeconds + ' 秒';
        App.$('acqHint').textContent = '允许 ' + cfg.minSeconds + ' ~ ' + cfg.maxSeconds
            + ' 秒的整数，保存后立即对后续采集生效';
        App.$('headerCycleText').textContent = '采集周期 ' + cfg.intervalSeconds + ' 秒';
        App.$('monitorCycleHint').textContent = '采集周期 ' + cfg.intervalSeconds
            + ' 秒，仅运行中的设备参与采集';
    }

    function loadAcq() {
        request('/api/monitor/acquisition')
            .then(function (cfg) {
                acqLoaded = true;
                applyAcq(cfg);
                acqMessage('');
            })
            .catch(function (err) {
                if (!err.stale) {
                    acqMessage(err.message);
                }
            });
    }

    function saveAcq(event) {
        event.preventDefault();
        var input = App.$('acqInterval');
        var raw = String(input.value == null ? '' : input.value).trim();
        if (!/^\d+$/.test(raw)) {
            acqMessage('采集周期必须是整数秒，请勿输入小数、空格或其它字符');
            input.focus();
            return;
        }
        var seconds = Number(raw);
        if (seconds < acq.min || seconds > acq.max) {
            acqMessage('采集周期需在 ' + acq.min + ' ~ ' + acq.max + ' 秒之间');
            input.focus();
            return;
        }
        var button = App.$('btnSaveAcq');
        button.disabled = true;
        acqMessage('');
        request('/api/monitor/acquisition', {
            method: 'PUT',
            body: JSON.stringify({intervalSeconds: seconds})
        }).then(function (cfg) {
            applyAcq(cfg);
            acqMessage('采集周期已更新为 ' + cfg.intervalSeconds + ' 秒，后续采集按新周期执行', 'success');
            toast('采集周期已更新为 ' + cfg.intervalSeconds + ' 秒', 'success');
        }).catch(function (err) {
            if (!err.stale) {
                acqMessage(err.message);
                toast(err.message, 'error');
            }
        }).then(function () {
            button.disabled = false;
        });
    }

    function statusBadge(status, label) {
        return '<span class="badge badge-' + escapeHtml(status) + '">' + escapeHtml(label || status) + '</span>';
    }

    function renderCards(list) {
        var container = App.$('monitorCards');
        if (!list || list.length === 0) {
            container.innerHTML = '<p class="empty">该类型下暂无设备</p>';
            return;
        }
        container.innerHTML = list.map(function (d) {
            var sensors = (d.sensors || []).map(function (s) {
                return '<div class="mon-item">'
                    + '<span class="k">' + escapeHtml(s.name) + '</span>'
                    + '<span class="v' + (s.outOfRange ? ' out' : '') + '">'
                    + s.value.toFixed(1) + '<small>' + escapeHtml(s.unit) + '</small></span>'
                    + '</div>';
            }).join('');
            var actions = '';
            if (d.canManage === true && d.status === 'RUNNING') {
                actions = '<button class="btn btn-sm btn-danger" data-mact="stop" data-id="'
                    + escapeHtml(d.deviceId) + '">停机</button>';
            } else if (d.canManage === true && d.status === 'STOPPED') {
                actions = '<button class="btn btn-sm btn-primary" data-mact="start" data-id="'
                    + escapeHtml(d.deviceId) + '">启动</button>';
            } else if (d.canManage === true) {
                actions = '<span class="hint">当前状态不允许启停</span>';
            }
            return '<div class="mon-card">'
                + '<div class="mon-head">'
                + '<span class="dev-id">' + escapeHtml(d.deviceId) + '</span>'
                + '<span class="dev-name">' + escapeHtml(d.deviceName) + '</span>'
                + statusBadge(d.status, d.statusLabel)
                + '</div>'
                + '<div class="mon-body">' + sensors + '</div>'
                + '<div class="mon-foot">' + actions
                + '<span class="hint" style="margin-left:auto">'
                + escapeHtml(d.lastCollectTime ? d.lastCollectTime + ' 采集' : '未采集')
                + '</span>'
                + '</div>'
                + '</div>';
        }).join('');
    }

    function load() {
        App.$('monitorTitle').textContent = '设备运行状态 · ' + (App.TYPE_LABEL[state.deviceType] || '');
        App.$('monitorCards').innerHTML = '<p class="empty">加载中…</p>';
        var seq = ++loadSeq;
        request('/api/monitor/devices?deviceType=' + encodeURIComponent(state.deviceType))
            .then(function (list) {
                if (seq === loadSeq) {
                    renderCards(list);
                    App.markUpdated();
                }
            })
            .catch(function (err) {
                if (!err.stale && seq === loadSeq) {
                    App.$('monitorCards').innerHTML = '<p class="empty">' + escapeHtml(err.message) + '</p>';
                    toast(err.message, 'error');
                }
            });
    }

    function changeStatus(deviceId, action) {
        request('/api/monitor/devices/' + encodeURIComponent(deviceId) + '/' + action, {method: 'POST'})
            .then(function () {
                toast(action === 'start' ? '设备已启动' : '设备已停机', 'success');
                load();
                // 通知总览与设备台账：状态变了，首页数字与列表都要跟着变
                App.notifyChange();
            })
            .catch(function (err) {
                toast(err.message, 'error');
            });
    }

    function collectOnce() {
        if (!App.isAdmin()) {
            return;
        }
        App.$('btnCollect').disabled = true;
        request('/api/monitor/collect', {method: 'POST'})
            .then(function (result) {
                toast('采集完成：' + result.deviceCount + ' 台设备 / ' + result.dataPoints
                    + ' 个数据点 / 新告警 ' + result.newAlarms + ' 条', 'success');
                load();
                App.notifyChange();
            })
            .catch(function (err) {
                toast(err.message, 'error');
            })
            .then(function () {
                App.$('btnCollect').disabled = false;
            });
    }

    function bind() {
        Array.prototype.forEach.call(document.querySelectorAll('#monitorTypes .seg'), function (seg) {
            seg.addEventListener('click', function () {
                Array.prototype.forEach.call(document.querySelectorAll('#monitorTypes .seg'), function (item) {
                    item.classList.toggle('active', item === seg);
                });
                state.deviceType = seg.getAttribute('data-mtype');
                load();
            });
        });

        App.$('btnRefreshMonitor').addEventListener('click', load);
        App.$('btnCollect').addEventListener('click', collectOnce);
        App.$('acqForm').addEventListener('submit', saveAcq);

        document.addEventListener('click', function (e) {
            var target = e.target.closest('[data-mact]');
            if (!target) {
                return;
            }
            changeStatus(target.getAttribute('data-id'), target.getAttribute('data-mact'));
        });

        document.addEventListener('session:cleared', function () {
            loadSeq++;
            acqLoaded = false;
            acqMessage('');
            App.$('monitorCards').textContent = '';
        });
        document.addEventListener('tab:shown', function (e) {
            // 首次进入任意页签先取一次周期，保证页头徽标与真实配置一致；
            // 之后每次进入运行监控都重新读取，避免多窗口改配置后显示过期。
            if (!acqLoaded || e.detail === 'monitor') {
                loadAcq();
            }
            if (e.detail === 'monitor') {
                load();
            }
        });
    }

    document.addEventListener('DOMContentLoaded', bind);
})();
