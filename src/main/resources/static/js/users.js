/* 管理员账号管理：使用服务器分页与权限校验，不在浏览器保存账号凭据。 */
(function () {
    'use strict';

    var App = window.App;
    var $ = App.$;
    var API = '/api/users';
    var pageNum = 1;
    var pageSize = 10;
    var filters = {};
    var users = [];
    var listSeq = 0;
    var editing = null;
    var resetting = null;
    var writing = false;

    function rowMessage(message) {
        $('usersTbody').innerHTML = '<tr><td class="empty" colspan="6">' + App.escapeHtml(message) + '</td></tr>';
    }

    function actionButton(action, userId, text, danger) {
        return '<button type="button" class="btn btn-sm' + (danger ? ' btn-danger' : '')
            + '" data-user-action="' + action + '" data-user-id="' + App.escapeHtml(userId) + '">' + text + '</button>';
    }

    function isOther(user) {
        return user && App.isAdmin() && String(user.id) !== String(App.getUser().id);
    }

    function renderUsers() {
        if (users.length === 0) {
            rowMessage('没有符合条件的账号');
            return;
        }
        $('usersTbody').innerHTML = users.map(function (user) {
            var actions = isOther(user)
                ? actionButton('edit', user.id, '编辑')
                    + actionButton(user.enabled ? 'disable' : 'enable', user.id, user.enabled ? '停用' : '启用', user.enabled)
                    + actionButton('reset', user.id, '重置密码')
                : '<span class="hint">当前账号</span>';
            return '<tr data-user-row="' + App.escapeHtml(user.id) + '">'
                + '<td class="mono">' + App.escapeHtml(user.username) + '</td>'
                + '<td>' + App.escapeHtml(user.displayName || '-') + '</td>'
                + '<td>' + App.escapeHtml(App.ROLE_LABEL[user.role] || user.role) + '</td>'
                + '<td><span class="badge badge-' + (user.enabled ? 'RUNNING">启用' : 'STOPPED">已停用') + '</span></td>'
                + '<td>' + (user.mustChangePassword ? '须修改' : '无') + '</td>'
                + '<td class="col-actions">' + actions + '</td></tr>';
        }).join('');
    }

    function renderPager(page) {
        $('usersPager').innerHTML = page.total === 0 ? '' :
            '<button type="button" data-user-page="prev"' + (pageNum <= 1 ? ' disabled' : '') + '>上一页</button>'
            + '<span>第 ' + pageNum + ' / ' + Number(page.pages) + ' 页，共 ' + Number(page.total) + ' 人</span>'
            + '<button type="button" data-user-page="next"' + (pageNum >= page.pages ? ' disabled' : '') + '>下一页</button>';
    }

    async function loadUsers() {
        if (!App.isAdmin()) {
            return;
        }
        var seq = ++listSeq;
        var params = new URLSearchParams({pageNum: pageNum, pageSize: pageSize});
        Object.keys(filters).forEach(function (key) {
            if (filters[key]) {
                params.set(key, filters[key]);
            }
        });
        users = [];
        $('usersPager').innerHTML = '';
        rowMessage('加载中…');
        try {
            var page = await App.request(API + '?' + params.toString());
            if (seq !== listSeq) {
                return;
            }
            if (pageNum > 1 && pageNum > page.pages) {
                pageNum = Math.max(1, page.pages);
                loadUsers();
                return;
            }
            pageNum = Number(page.pageNum);
            users = page.list || [];
            renderUsers();
            renderPager(page);
        } catch (err) {
            if (!err.stale && seq === listSeq) {
                rowMessage(err.message);
            }
        }
    }

    function applyFilters() {
        filters = {
            username: $('qUserUsername').value.trim(),
            role: $('qUserRole').value,
            enabled: $('qUserEnabled').value
        };
        pageNum = 1;
        loadUsers();
    }

    function openForm(user) {
        if (!App.isAdmin() || writing || (user && !isOther(user))) {
            return;
        }
        editing = user;
        $('userForm').reset();
        App.formMessage('userFormError', '');
        $('userFormTitle').textContent = user ? '编辑用户' : '新增用户';
        $('uUsername').value = user ? user.username : '';
        $('uUsername').readOnly = !!user;
        $('uDisplayName').value = user ? user.displayName || '' : '';
        $('uRole').value = user ? user.role : 'VIEWER';
        $('uTemporaryPassword').disabled = !!user;
        $('uTemporaryPasswordField').classList.toggle('hidden', !!user);
        $('userFormModal').classList.remove('hidden');
        $(user ? 'uDisplayName' : 'uUsername').focus();
    }

    function openReset(user) {
        if (!isOther(user) || writing) {
            return;
        }
        resetting = user;
        $('userResetForm').reset();
        App.formMessage('userResetError', '');
        $('userResetInfo').textContent = '将为 ' + user.username + ' 设置临时密码。该账号的现有会话失效，下次登录必须改密。';
        $('userResetModal').classList.remove('hidden');
        $('rTemporaryPassword').focus();
    }

    function setWriting(value) {
        writing = value;
        $('btnSaveUser').disabled = value;
        $('btnResetUserPassword').disabled = value;
    }

    async function saveUser(event) {
        event.preventDefault();
        if (!App.isAdmin() || writing) {
            return;
        }
        var user = editing;
        var displayName = $('uDisplayName').value.trim();
        var role = $('uRole').value;
        if (!displayName) {
            App.formMessage('userFormError', '请填写显示名称');
            $('uDisplayName').focus();
            return;
        }
        var path = API;
        var payload = {};
        if (user) {
            if (!isOther(user)) {
                return;
            }
            path += '/' + encodeURIComponent(user.id);
            if (displayName !== user.displayName) {
                payload.displayName = displayName;
            }
            if (role !== user.role) {
                payload.role = role;
            }
            if (Object.keys(payload).length === 0) {
                App.closeModal($('userFormModal'));
                return;
            }
        } else {
            payload = {username: $('uUsername').value.trim(), displayName: displayName, role: role,
                temporaryPassword: $('uTemporaryPassword').value};
        }
        setWriting(true);
        App.formMessage('userFormError', '');
        try {
            await App.request(path, {method: user ? 'PATCH' : 'POST', body: JSON.stringify(payload)});
            App.closeModal($('userFormModal'));
            App.toast(user ? '账号已更新' : '账号已创建', 'success');
            loadUsers();
        } catch (err) {
            App.formMessage('userFormError', err.message);
        } finally {
            $('uTemporaryPassword').value = '';
            setWriting(false);
        }
    }

    async function resetPassword(event) {
        event.preventDefault();
        if (!isOther(resetting) || writing) {
            return;
        }
        setWriting(true);
        App.formMessage('userResetError', '');
        try {
            await App.request(API + '/' + encodeURIComponent(resetting.id) + '/reset-password', {
                method: 'POST', body: JSON.stringify({temporaryPassword: $('rTemporaryPassword').value})
            });
            App.closeModal($('userResetModal'));
            App.toast('密码已重置', 'success');
            loadUsers();
        } catch (err) {
            App.formMessage('userResetError', err.message);
        } finally {
            $('rTemporaryPassword').value = '';
            setWriting(false);
        }
    }

    async function changeEnabled(user, enabled) {
        if (!isOther(user) || writing) {
            return;
        }
        var action = enabled ? '启用' : '停用';
        var ok = await App.confirm('确定' + action + '账号 ' + user.username + ' 吗？'
            + (enabled ? '' : '该账号的现有会话将失效。'), {title: action + '账号', okText: action,
            okStyle: enabled ? 'btn-primary' : 'btn-danger'});
        if (!ok || !isOther(user)) {
            return;
        }
        setWriting(true);
        try {
            await App.request(API + '/' + encodeURIComponent(user.id), {
                method: 'PATCH', body: JSON.stringify({enabled: enabled})
            });
            App.toast('账号已' + action, 'success');
            loadUsers();
        } catch (err) {
            App.toast(err.message, 'error');
        } finally {
            setWriting(false);
        }
    }

    document.addEventListener('DOMContentLoaded', function () {
        document.addEventListener('tab:shown', function (event) {
            if (event.detail === 'users') {
                loadUsers();
            }
        });
        document.addEventListener('session:cleared', function () {
            listSeq++;
            pageNum = 1;
            filters = {};
            users = [];
            $('usersFilterForm').reset();
            $('usersTbody').textContent = '';
            $('usersPager').textContent = '';
        });
        $('usersFilterForm').addEventListener('submit', function (event) {
            event.preventDefault();
            applyFilters();
        });
        $('btnResetUserFilters').addEventListener('click', function (event) {
            event.preventDefault();
            $('usersFilterForm').reset();
            applyFilters();
        });
        $('btnCreateUser').addEventListener('click', function () { openForm(null); });
        $('userForm').addEventListener('submit', saveUser);
        $('userResetForm').addEventListener('submit', resetPassword);
        $('userFormModal').addEventListener('modal:closed', function () {
            editing = null;
            $('userForm').reset();
            App.formMessage('userFormError', '');
        });
        $('userResetModal').addEventListener('modal:closed', function () {
            resetting = null;
            $('userResetForm').reset();
            App.formMessage('userResetError', '');
        });
        $('usersPager').addEventListener('click', function (event) {
            var button = event.target.closest('[data-user-page]');
            if (button && !button.disabled) {
                pageNum += button.dataset.userPage === 'next' ? 1 : -1;
                loadUsers();
            }
        });
        $('usersTbody').addEventListener('click', function (event) {
            var button = event.target.closest('[data-user-action]');
            if (!button || writing) {
                return;
            }
            var user = users.find(function (item) { return String(item.id) === button.dataset.userId; });
            switch (button.dataset.userAction) {
                case 'edit': if (user) { openForm(user); } break;
                case 'reset': openReset(user); break;
                case 'disable': changeEnabled(user, false); break;
                case 'enable': changeEnabled(user, true); break;
            }
        });
    });
})();
