/* =====================================================================
   告警管理模块（AM-01 ~ AM-05）
   @author 王瑜琳
   ===================================================================== */
(function () {
    'use strict';

    var App = window.App;
    var request = App.request;
    var escapeHtml = App.escapeHtml;
    var dash = App.dash;
    var toast = App.toast;

    var state = {
        pageNum: 1,
        pageSize: 10,
        view: 'list',
        alarms: [],
        handlingId: null,
        editingThresholdId: null,
        thresholds: [],
        /* 已勾选的告警主键：id -> true，翻页/改筛选时清空 */
        selected: {},
        /* true 表示处理弹窗处于批量模式，提交走批量接口 */
        batchMode: false
    };

    /** 告警列表请求序号，避免并发响应互相覆盖 */
    var listSeq = 0;

    /* ------------------------------ 告警列表 ------------------------------ */

    function loadAlarms() {
        var params = new URLSearchParams();
        if (App.$('qAlarmStatus').value) {
            params.set('status', App.$('qAlarmStatus').value);
        }
        if (App.$('qAlarmLevel').value) {
            params.set('alarmLevel', App.$('qAlarmLevel').value);
        }
        params.set('pageNum', state.pageNum);
        params.set('pageSize', state.pageSize);

        var tbody = App.$('alarmTbody');
        tbody.innerHTML = '<tr><td colspan="9" class="empty">加载中…</td></tr>';
        var seq = ++listSeq;
        request('/api/alarms?' + params.toString())
            .then(function (page) {
                if (seq !== listSeq) {
                    return;
                }
                state.alarms = page.list || [];
                renderAlarmRows(state.alarms);
                renderAlarmPager(page);
                App.markUpdated();
                /* 顺带刷新左侧导航的未处理告警计数 */
                App.refreshAlarmBadge();
            })
            .catch(function (err) {
                if (err.stale || seq !== listSeq) {
                    return;
                }
                tbody.innerHTML = '<tr><td colspan="9" class="empty">' + escapeHtml(err.message) + '</td></tr>';
                toast(err.message, 'error');
            });
    }

    function renderAlarmRows(list) {
        var tbody = App.$('alarmTbody');
        if (!list || list.length === 0) {
            tbody.innerHTML = '<tr><td colspan="9" class="empty">暂无告警记录</td></tr>';
            syncSelection();
            return;
        }
        tbody.innerHTML = list.map(function (a) {
            // 待处理给「处理」按钮；已处理给「查看」，用于回看处理人与处理意见
            var action = a.canHandle === true
                ? '<button class="btn btn-sm btn-primary" data-alarm-handle="' + escapeHtml(a.id) + '">处理</button>'
                : '<button class="btn btn-sm" data-alarm-view="' + escapeHtml(a.id) + '">查看</button>';
            var checked = state.selected[a.id] === true;
            // 已处理或无权处理的告警不可勾选，避免批量提交后才发现被跳过
            var box = '<input type="checkbox" class="alarm-check" data-alarm-check="' + escapeHtml(a.id) + '"'
                + (a.canHandle === true ? '' : ' disabled title="该告警已处理或无权处理"')
                + (checked ? ' checked' : '')
                + ' aria-label="选择告警 ' + escapeHtml(a.alarmNo) + '">';
            return '<tr' + (checked ? ' class="row-selected"' : '') + '>'
                + '<td class="col-check">' + box + '</td>'
                + '<td class="mono">' + escapeHtml(a.alarmNo) + '</td>'
                + '<td><div class="cell-main">' + escapeHtml(a.deviceName) + '</div>'
                + '<div class="cell-sub mono">' + escapeHtml(a.deviceId) + '</div></td>'
                + '<td>' + escapeHtml(a.paramName) + '</td>'
                + '<td>' + (a.actualValue === null ? '-' : a.actualValue.toFixed(1)) + '</td>'
                + '<td><span class="badge badge-' + escapeHtml(a.alarmLevel) + '">'
                + escapeHtml(a.alarmLevelLabel) + '</span></td>'
                + '<td><span class="badge badge-' + escapeHtml(a.status) + '">'
                + escapeHtml(a.statusLabel) + '</span></td>'
                + '<td>' + escapeHtml(dash(a.triggerTime)) + '</td>'
                + '<td class="col-actions">' + action + '</td>'
                + '</tr>';
        }).join('');
        syncSelection();
    }

    /* ------------------------------ 批量选择 ------------------------------ */

    function selectedIds() {
        return Object.keys(state.selected).map(Number);
    }

    /** 同步「已选 N 条」提示、批量按钮可用性与表头全选/半选状态 */
    function syncSelection() {
        var count = selectedIds().length;
        App.$('alarmSelectedInfo').textContent = count === 0 ? '未选择告警' : '已选 ' + count + ' 条';
        App.$('btnBatchHandle').disabled = count === 0 || !App.canUseApp();

        var selectable = document.querySelectorAll('#alarmTbody .alarm-check:not(:disabled)');
        var checked = document.querySelectorAll('#alarmTbody .alarm-check:checked');
        var all = App.$('alarmSelectAll');
        all.disabled = selectable.length === 0;
        all.checked = selectable.length > 0 && checked.length === selectable.length;
        all.indeterminate = checked.length > 0 && checked.length < selectable.length;
    }

    function clearSelection() {
        state.selected = {};
        Array.prototype.forEach.call(document.querySelectorAll('#alarmTbody .alarm-check'), function (box) {
            box.checked = false;
            box.closest('tr').classList.remove('row-selected');
        });
        syncSelection();
    }

    function renderAlarmPager(page) {
        var pager = App.$('alarmPager');
        if (!page || page.total === 0) {
            pager.innerHTML = '';
            return;
        }
        pager.innerHTML = '<button data-apage="prev"' + (page.pageNum <= 1 ? ' disabled' : '') + '>上一页</button>'
            + '<span>第 ' + page.pageNum + ' / ' + page.pages + ' 页，共 ' + page.total + ' 条</span>'
            + '<button data-apage="next"' + (page.pageNum >= page.pages ? ' disabled' : '') + '>下一页</button>';
    }

    function openHandle(alarm) {
        if (!alarm || alarm.canHandle !== true || !App.canUseApp()) {
            return;
        }
        state.handlingId = alarm.id;
        state.batchMode = false;
        App.$('handleModalTitle').textContent = '处理告警';
        App.$('handleAlarmInfo').textContent = '告警编号：' + (alarm.alarmNo || alarm.id) + '。系统将记录当前账号为处理人。';
        App.$('hMeasure').value = '';
        App.$('handleModal').classList.remove('hidden');
        App.$('hMeasure').focus();
    }

    /** 已处理告警的处理意见回看：只读弹窗，不提供再次处理入口 */
    function openAlarmDetail(alarm) {
        if (!alarm) {
            return;
        }
        var handled = alarm.status === 'HANDLED';
        var fields = [
            ['告警编号', alarm.alarmNo],
            ['设备', alarm.deviceName + '（' + alarm.deviceId + '）'],
            ['参数', alarm.paramName],
            ['实际值 / 阈值', (alarm.actualValue === null ? '-' : alarm.actualValue.toFixed(1))
                + ' / ' + (alarm.thresholdValue === null ? '-' : alarm.thresholdValue.toFixed(1))],
            ['告警级别', alarm.alarmLevelLabel],
            ['触发时间', alarm.triggerTime],
            ['处理状态', alarm.statusLabel],
            ['处理人', handled ? dash(alarm.handler) : '-'],
            ['处理时间', handled ? dash(alarm.handleTime) : '-']
        ];
        var info = fields.map(function (pair) {
            return '<div class="info-item"><span class="k">' + escapeHtml(pair[0]) + '</span>'
                + '<span class="v">' + escapeHtml(dash(pair[1])) + '</span></div>';
        }).join('');
        var measure = handled
            ? '<div class="alarm-measure">' + escapeHtml(dash(alarm.handleMeasure)) + '</div>'
            : '<p class="empty">该告警尚未处理，暂无处理意见。</p>';
        App.$('alarmDetailBody').innerHTML =
            '<div class="detail-section"><h4>告警信息</h4><div class="info-grid">' + info + '</div></div>'
            + '<div class="detail-section"><h4>处理意见</h4>' + measure + '</div>';
        App.$('alarmDetailModal').classList.remove('hidden');
    }

    /** 打开批量处理弹窗：复用单条处理弹窗，只是提示文案与提交接口不同 */
    function openBatchHandle() {
        var ids = selectedIds();
        if (ids.length === 0 || !App.canUseApp()) {
            return;
        }
        state.batchMode = true;
        state.handlingId = null;
        App.$('handleModalTitle').textContent = '批量处理告警';
        App.$('handleAlarmInfo').textContent = '已选择 ' + ids.length
            + ' 条告警，将统一记录当前账号为处理人并写入同一条处理措施。';
        App.$('hMeasure').value = '';
        App.$('handleModal').classList.remove('hidden');
        App.$('hMeasure').focus();
    }

    function submitHandle() {
        var batch = state.batchMode === true;
        if (!batch && state.handlingId === null) {
            return;
        }
        if (!App.canUseApp()) {
            return;
        }
        var measure = App.$('hMeasure').value.trim();
        if (!measure) {
            toast('请填写处理措施', 'error');
            return;
        }
        var ids = batch ? selectedIds() : null;
        if (batch && ids.length === 0) {
            toast('请先勾选需要处理的告警', 'error');
            return;
        }
        var url = batch
            ? '/api/alarms/batch-handle'
            : '/api/alarms/' + encodeURIComponent(state.handlingId) + '/handle';
        request(url, {
            method: batch ? 'POST' : 'PATCH',
            body: JSON.stringify(batch ? {ids: ids, measure: measure} : {measure: measure})
        }).then(function (result) {
            App.closeModal(App.$('handleModal'));
            if (batch) {
                var skipped = result && result.skipped ? result.skipped : 0;
                toast('已处理 ' + (result ? result.handled : ids.length) + ' 条'
                    + (skipped > 0 ? '，跳过 ' + skipped + ' 条（已处理或无权处理）' : ''), 'success');
                clearSelection();
            } else {
                toast('告警已处理', 'success');
            }
            // 由 notifyChange 广播，告警页与总览页各自刷新，避免重复请求
            App.notifyChange();
        }).catch(function (err) {
            toast(err.message, 'error');
        });
    }

    /* ------------------------------ 阈值配置 ------------------------------ */

    function fillParamOptions(deviceType, selectedKey) {
        var options = App.SENSOR_OPTIONS[deviceType] || [];
        App.$('tParamKey').innerHTML = options.map(function (item) {
            return '<option value="' + item.key + '"'
                + (item.key === selectedKey ? ' selected' : '') + '>' + item.label + '</option>';
        }).join('');
    }

    function loadThresholds() {
        var tbody = App.$('thresholdTbody');
        var colCount = App.isAdmin() ? 6 : 5;
        var statusRow = function (message) {
            tbody.innerHTML = '<tr><td colspan="' + colCount + '" class="empty">' + escapeHtml(message) + '</td></tr>';
        };
        statusRow('加载中…');
        request('/api/alarm-thresholds')
            .then(function (list) {
                state.thresholds = list || [];
                if (state.thresholds.length === 0) {
                    statusRow('暂无阈值配置');
                    return;
                }
                tbody.innerHTML = list.map(function (t) {
                    return '<tr>'
                        + '<td>' + escapeHtml(t.deviceTypeLabel) + '</td>'
                        + '<td>' + escapeHtml(t.expression) + '</td>'
                        + '<td><span class="badge badge-' + escapeHtml(t.alarmLevel) + '">'
                        + escapeHtml(t.alarmLevelLabel) + '</span></td>'
                        + '<td>' + (t.enabled ? '<span class="badge badge-RUNNING">启用</span>'
                            : '<span class="badge badge-STOPPED">停用</span>') + '</td>'
                        + '<td class="hint">' + escapeHtml(dash(t.remark)) + '</td>'
                        + (App.isAdmin() ? '<td class="col-actions">'
                            + '<button class="btn btn-sm" data-th-edit="' + escapeHtml(t.id) + '">编辑</button>'
                            + '<button class="btn btn-sm" data-th-toggle="' + escapeHtml(t.id) + '" data-enabled="'
                            + (t.enabled ? 'false' : 'true') + '">' + (t.enabled ? '停用' : '启用') + '</button>'
                            + '<button class="btn btn-sm btn-danger" data-th-del="' + escapeHtml(t.id) + '">删除</button>'
                            + '</td>' : '')
                        + '</tr>';
                }).join('');
            })
            .catch(function (err) {
                if (!err.stale) {
                    statusRow(err.message);
                    toast(err.message, 'error');
                }
            });
    }

    function openThreshold(threshold) {
        if (!App.isAdmin()) {
            return;
        }
        state.editingThresholdId = threshold ? threshold.id : null;
        App.$('thresholdTitle').textContent = threshold ? '编辑阈值' : '新增阈值';
        App.$('tDeviceType').value = threshold ? threshold.deviceType : 'CHILLER';
        App.$('tDeviceType').disabled = !!threshold;
        App.$('tCompareOp').value = threshold ? threshold.compareOp : 'GT';
        App.$('tThresholdValue').value = threshold ? threshold.thresholdValue : '';
        App.$('tDeviationPercent').value = threshold && threshold.deviationPercent ? threshold.deviationPercent : '';
        App.$('tAlarmLevel').value = threshold ? threshold.alarmLevel : 'WARNING';
        App.$('tEnabled').value = threshold ? String(threshold.enabled) : 'true';
        App.$('tRemark').value = threshold ? (threshold.remark || '') : '';
        fillParamOptions(App.$('tDeviceType').value, threshold ? threshold.paramKey : null);
        App.$('thresholdModal').classList.remove('hidden');
    }

    function saveThreshold() {
        if (!App.isAdmin()) {
            return;
        }
        var deviceType = App.$('tDeviceType').value;
        var compareOp = App.$('tCompareOp').value;
        var payload = {
            deviceType: deviceType,
            paramKey: App.$('tParamKey').value,
            compareOp: compareOp,
            thresholdValue: Number(App.$('tThresholdValue').value),
            deviationPercent: App.$('tDeviationPercent').value === ''
                ? null : Number(App.$('tDeviationPercent').value),
            alarmLevel: App.$('tAlarmLevel').value,
            enabled: App.$('tEnabled').value === 'true',
            remark: App.$('tRemark').value.trim()
        };
        if (App.$('tThresholdValue').value === '' || isNaN(payload.thresholdValue)) {
            toast('请填写有效的阈值', 'error');
            return;
        }
        var isEdit = state.editingThresholdId !== null;
        var url = isEdit ? '/api/alarm-thresholds/' + state.editingThresholdId : '/api/alarm-thresholds';
        request(url, {
            method: isEdit ? 'PUT' : 'POST',
            body: JSON.stringify(payload)
        }).then(function () {
            App.$('thresholdModal').classList.add('hidden');
            toast(isEdit ? '阈值已更新' : '阈值已新增', 'success');
            loadThresholds();
        }).catch(function (err) {
            toast(err.message, 'error');
        });
    }

    /* ------------------------------ 初始化 ------------------------------ */

    function selectView(view) {
        state.view = view;
        document.querySelectorAll('#tab-alarm [data-aview]').forEach(function (item) {
            item.classList.toggle('active', item.dataset.aview === view);
        });
        App.$('alarmListView').classList.toggle('hidden', view !== 'list');
        App.$('thresholdView').classList.toggle('hidden', view !== 'threshold');
        App.$('alarmTitle').textContent = view === 'threshold' ? '阈值配置' : '告警记录';
    }

    function loadView() {
        if (state.view === 'threshold') {
            loadThresholds();
        } else {
            loadAlarms();
        }
    }

    function bind() {
        App.$('qAlarmStatus').addEventListener('change', function () {
            state.pageNum = 1;
            clearSelection();
            loadAlarms();
        });
        App.$('qAlarmLevel').addEventListener('change', function () {
            state.pageNum = 1;
            clearSelection();
            loadAlarms();
        });
        App.$('btnRefreshAlarm').addEventListener('click', loadAlarms);
        App.$('btnSubmitHandle').addEventListener('click', submitHandle);
        App.$('btnBatchHandle').addEventListener('click', openBatchHandle);

        /* 单行勾选：事件委托到 tbody，翻页重绘后无需重新绑定 */
        App.$('alarmTbody').addEventListener('change', function (e) {
            var box = e.target.closest('.alarm-check');
            if (!box) {
                return;
            }
            var id = box.getAttribute('data-alarm-check');
            if (box.checked) {
                state.selected[id] = true;
            } else {
                delete state.selected[id];
            }
            box.closest('tr').classList.toggle('row-selected', box.checked);
            syncSelection();
        });

        /* 全选只作用于本页可勾选的告警（已处理/无权限的置灰项不参与） */
        App.$('alarmSelectAll').addEventListener('change', function () {
            var checked = this.checked;
            Array.prototype.forEach.call(
                document.querySelectorAll('#alarmTbody .alarm-check:not(:disabled)'),
                function (box) {
                    box.checked = checked;
                    var id = box.getAttribute('data-alarm-check');
                    if (checked) {
                        state.selected[id] = true;
                    } else {
                        delete state.selected[id];
                    }
                    box.closest('tr').classList.toggle('row-selected', checked);
                });
            syncSelection();
        });
        App.$('handleModal').addEventListener('modal:closed', function () {
            state.handlingId = null;
            state.batchMode = false;
            App.$('hMeasure').value = '';
        });
        App.$('btnAddThreshold').addEventListener('click', function () {
            openThreshold(null);
        });
        App.$('btnSaveThreshold').addEventListener('click', saveThreshold);
        App.$('tDeviceType').addEventListener('change', function () {
            fillParamOptions(this.value, null);
        });

        Array.prototype.forEach.call(document.querySelectorAll('[data-aview]'), function (seg) {
            seg.addEventListener('click', function () {
                selectView(seg.dataset.aview);
                loadView();
            });
        });

        App.$('alarmPager').addEventListener('click', function (e) {
            var btn = e.target.closest('button[data-apage]');
            if (!btn || btn.disabled) {
                return;
            }
            state.pageNum += btn.getAttribute('data-apage') === 'next' ? 1 : -1;
            clearSelection();
            loadAlarms();
        });

        document.addEventListener('click', function (e) {
            var handleBtn = e.target.closest('[data-alarm-handle]');
            if (handleBtn) {
                var alarm = state.alarms.find(function (item) {
                    return String(item.id) === handleBtn.dataset.alarmHandle;
                });
                openHandle(alarm);
                return;
            }
            var viewBtn = e.target.closest('[data-alarm-view]');
            if (viewBtn) {
                openAlarmDetail(state.alarms.find(function (item) {
                    return String(item.id) === viewBtn.dataset.alarmView;
                }));
                return;
            }
            if (!App.isAdmin()) {
                return;
            }
            var editBtn = e.target.closest('[data-th-edit]');
            if (editBtn) {
                var id = Number(editBtn.getAttribute('data-th-edit'));
                var found = state.thresholds.filter(function (t) {
                    return t.id === id;
                })[0];
                openThreshold(found);
                return;
            }
            var toggleBtn = e.target.closest('[data-th-toggle]');
            if (toggleBtn) {
                var tid = Number(toggleBtn.getAttribute('data-th-toggle'));
                var enabled = toggleBtn.getAttribute('data-enabled') === 'true';
                request('/api/alarm-thresholds/' + tid + '/enabled?enabled=' + enabled, {method: 'PATCH'})
                    .then(function () {
                        toast(enabled ? '阈值已启用' : '阈值已停用', 'success');
                        loadThresholds();
                    })
                    .catch(function (err) {
                        toast(err.message, 'error');
                    });
                return;
            }
            var delBtn = e.target.closest('[data-th-del]');
            if (delBtn) {
                App.confirm('确认删除该阈值配置吗？删除后该参数不再参与自动判定。', {
                    title: '删除阈值',
                    okText: '删除'
                }).then(function (ok) {
                    if (!ok) {
                        return;
                    }
                    request('/api/alarm-thresholds/' + delBtn.getAttribute('data-th-del'), {method: 'DELETE'})
                        .then(function () {
                            toast('阈值已删除', 'success');
                            loadThresholds();
                        })
                        .catch(function (err) {
                            toast(err.message, 'error');
                        });
                });
            }
        });

        document.addEventListener('session:cleared', function () {
            listSeq++;
            state.alarms = [];
            state.thresholds = [];
            state.handlingId = null;
            state.editingThresholdId = null;
            App.$('alarmTbody').textContent = '';
            App.$('thresholdTbody').textContent = '';
            App.$('alarmPager').textContent = '';
            selectView('list');
        });
        document.addEventListener('tab:shown', function (e) {
            if (e.detail === 'alarm') {
                loadView();
            }
        });

        // 设备启停、采集后同步刷新告警数量
        document.addEventListener('data:changed', function () {
            if (!App.$('tab-alarm').classList.contains('hidden')) {
                loadView();
            }
        });
    }

    /* 供总览页调用：跳转后预置筛选、直接打开处理弹窗 */
    App.filterAlarms = function (options) {
        selectView('list');
        var opts = options || {};
        App.$('qAlarmStatus').value = opts.status || '';
        App.$('qAlarmLevel').value = opts.alarmLevel || '';
        state.pageNum = 1;
        loadAlarms();
    };
    App.openHandleAlarm = function (alarm) {
        if (!alarm || alarm.canHandle !== true || !App.canUseApp()) {
            return;
        }
        selectView('list');
        App.showTab('alarm');
        openHandle(alarm);
    };

    document.addEventListener('DOMContentLoaded', bind);
})();
