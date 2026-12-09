/* 登录、会话恢复、退出与账号自助改密。密码和令牌不写入浏览器存储。 */
(function () {
    'use strict';

    var App = window.App;
    var $ = App.$;
    var AUTH = '/api/auth/';
    var busy = false;

    function setBusy(value) {
        busy = value;
        ['btnLogin', 'btnLogout', 'btnPasswordLogout', 'btnSavePassword', 'btnCancelPassword'].forEach(function (id) {
            $(id).disabled = value;
        });
    }

    function prepareCsrf() {
        // 预取当前会话的令牌；失败不阻塞只读页面，下次提交再尝试。
        App.getCsrf().catch(function () {});
    }

    function showLogin(message) {
        App.setUser(null);
        $('signedInName').textContent = '';
        $('signedInUsername').textContent = '';
        $('signedInRole').textContent = '';
        delete $('signedInRole').dataset.role;
        $('passwordAccount').textContent = '';
        $('passwordForm').reset();
        App.formMessage('passwordError', '');
        $('loginForm').reset();
        $('loginStatus').textContent = message || '使用管理员开通的账号登录。';
        App.formMessage('loginError', '');
        $('passwordView').classList.add('hidden');
        $('loginView').classList.remove('hidden');
        $('loginUsername').focus();
        prepareCsrf();
    }

    function showApp(load) {
        $('loginView').classList.add('hidden');
        $('passwordView').classList.add('hidden');
        $('appShell').classList.remove('hidden');
        if (load) {
            App.load();
        }
    }

    function showPassword() {
        var user = App.getUser();
        if (!user) {
            return;
        }
        $('appShell').classList.add('hidden');
        $('loginView').classList.add('hidden');
        $('passwordForm').reset();
        App.formMessage('passwordError', '');
        $('passwordAccount').textContent = user.username + ' · ' + App.ROLE_LABEL[user.role];
        $('passwordTitle').textContent = user.mustChangePassword ? '请先修改临时密码' : '修改密码';
        $('passwordStatus').textContent = user.mustChangePassword
            ? '请先设置新密码，然后重新登录以使用平台。'
            : '密码修改成功后，当前账号的所有会话将退出，请用新密码重新登录。';
        $('btnCancelPassword').classList.toggle('hidden', user.mustChangePassword);
        $('passwordView').classList.remove('hidden');
        $('currentPassword').focus();
    }

    function acceptUser(user) {
        if (!user || !user.enabled || !Object.prototype.hasOwnProperty.call(App.ROLE_LABEL, user.role)) {
            throw new Error('未能获取有效的账号信息，请重新登录');
        }
        App.setUser(user);
        $('signedInName').textContent = user.displayName || user.username;
        $('signedInUsername').textContent = user.username;
        $('signedInRole').textContent = App.ROLE_LABEL[user.role];
        $('signedInRole').dataset.role = user.role;
        $('loginForm').reset();
        prepareCsrf();
        if (user.mustChangePassword) {
            showPassword();
        } else {
            showApp(true);
        }
    }

    async function initialize() {
        setBusy(true);
        try {
            acceptUser(await App.request(AUTH + 'me'));
        } catch (err) {
            showLogin();
            if (err.status !== 401) {
                App.formMessage('loginError', err.message);
            }
        } finally {
            $('loginUsername').disabled = false;
            $('loginPassword').disabled = false;
            setBusy(false);
            if (!App.getUser()) {
                $('loginUsername').focus();
            }
        }
    }

    async function login(event) {
        event.preventDefault();
        if (busy) {
            return;
        }
        setBusy(true);
        App.formMessage('loginError', '');
        try {
            var user = await App.request(AUTH + 'login', {
                method: 'POST',
                body: JSON.stringify({username: $('loginUsername').value.trim(), password: $('loginPassword').value})
            });
            acceptUser(user);
        } catch (err) {
            App.formMessage('loginError', err.status === 401 ? '用户名或密码不正确，或账号不可用' : err.message);
            $('loginPassword').focus();
        } finally {
            $('loginPassword').value = '';
            setBusy(false);
        }
    }

    async function logout() {
        if (busy || !App.getUser()) {
            return;
        }
        setBusy(true);
        App.formMessage('passwordError', '');
        try {
            await App.request(AUTH + 'logout', {method: 'POST'});
            showLogin('已退出登录。');
        } catch (err) {
            App.formMessage('passwordError', err.message);
            App.toast(err.message, 'error');
        } finally {
            setBusy(false);
        }
    }

    async function changePassword(event) {
        event.preventDefault();
        if (busy || !App.getUser()) {
            return;
        }
        var newPassword = $('newPassword').value;
        if (newPassword !== $('confirmPassword').value) {
            App.formMessage('passwordError', '两次输入的新密码不一致');
            $('confirmPassword').focus();
            return;
        }
        setBusy(true);
        App.formMessage('passwordError', '');
        try {
            await App.request(AUTH + 'change-password', {
                method: 'POST',
                body: JSON.stringify({currentPassword: $('currentPassword').value, newPassword: newPassword})
            });
            showLogin('密码已修改，请使用新密码登录。');
        } catch (err) {
            App.formMessage('passwordError', err.message);
        } finally {
            $('passwordForm').reset();
            setBusy(false);
        }
    }

    document.addEventListener('DOMContentLoaded', function () {
        $('loginForm').addEventListener('submit', login);
        $('passwordForm').addEventListener('submit', changePassword);
        $('btnChangePassword').addEventListener('click', showPassword);
        $('btnCancelPassword').addEventListener('click', function () {
            if (App.canUseApp() && !busy) {
                $('passwordForm').reset();
                App.formMessage('passwordError', '');
                showApp(false);
                $('btnChangePassword').focus();
            }
        });
        $('btnLogout').addEventListener('click', logout);
        $('btnPasswordLogout').addEventListener('click', logout);
        document.addEventListener('session:expired', function () {
            showLogin('登录已失效，请重新登录。');
        });
        initialize();
    });

    // 从浏览器历史缓存恢复时，不直接展示旧会话的页面。
    window.addEventListener('pagehide', function () {
        $('appShell').classList.add('hidden');
        $('passwordView').classList.add('hidden');
    });
    window.addEventListener('pageshow', function (event) {
        if (event.persisted) {
            window.location.reload();
        }
    });
})();
