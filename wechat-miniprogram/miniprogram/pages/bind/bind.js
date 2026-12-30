const api = require('../../utils/api');
const fmt = require('../../utils/format');

Page({
  data: {
    icons: fmt.ICONS,
    stage: 'checking',
    isAddMode: false,
    focused: false,
    pairCode: '',
    pairDigits: ['', '', '', '', '', ''],
    submitting: false,
    errorMsg: ''
  },

  onLoad(options) {
    if (options && options.mode === 'add') {
      this.setData({ stage: 'input', isAddMode: true });
      if (typeof wx !== 'undefined' && typeof wx.setNavigationBarTitle === 'function') {
        wx.setNavigationBarTitle({ title: '添加亲属家庭' });
      }
      return;
    }
    if (options && options.retry === '1') {
      this.setData({ stage: 'error' });
      return;
    }
    return this.checkBinding();
  },

  async checkBinding() {
    if (this.checking || this.closed) return;
    this.checking = true;
    this.setData({ stage: 'checking' });
    try {
      const family = await getApp().ensureFamily();
      if (this.closed) return;
      if (family) this.openToday();
      else this.setData({ stage: 'input' });
    } catch (err) {
      if (!this.closed) this.setData({ stage: 'error', errorMsg: '' });
    } finally {
      this.checking = false;
    }
  },

  openToday(justBound = false) {
    wx.switchTab({
      url: '/pages/today/today',
      success: () => {
        if (justBound) wx.showToast({ title: '绑定成功', icon: 'success' });
      },
      fail: () => wx.reLaunch({
        url: '/pages/today/today',
        fail: () => {
          if (!this.closed) this.setData({ stage: 'error', submitting: false });
        }
      })
    });
  },

  onFocusChange(e) {
    this.setData({ focused: e.type === 'focus' });
  },

  onPrimaryTap() {
    if (this.data.pairCode) return this.onRedeemPairCode();
    this.onPasteClipboard();
  },

  onUnload() {
    this.closed = true;
  },

  setCode(pairCode) {
    this.setData({
      pairCode,
      pairDigits: Array.from({ length: 6 }, (_, index) => pairCode[index] || ''),
      errorMsg: ''
    });
  },

  onPairInput(e) {
    const previous = this.data.pairCode;
    if (this.data.submitting || this.readingClipboard) return previous;
    const raw = String(e.detail.value || '');
    const code = /^\d{0,6}$/.test(raw) ? raw : fmt.extractSixDigitCode(raw);
    if (!code && raw) {
      this.setData({ errorMsg: '请粘贴 6 位绑定码' });
      return previous;
    }
    // 一次粘贴完整数字时直接绑定，逐位键入仍允许核对后确认。
    const pasted = code.length === 6 && (previous.length < 5 || !code.startsWith(previous));
    this.setCode(code);
    if (pasted) this.onRedeemPairCode();
    return code;
  },

  onPasteClipboard() {
    if (this.data.submitting || this.readingClipboard) return;
    this.readingClipboard = true;
    wx.getClipboardData({
      success: (res) => {
        this.readingClipboard = false;
        if (this.closed) return;
        const code = fmt.extractSixDigitCode(res.data);
        if (!code) {
          this.setData({ errorMsg: '剪贴板中没有有效的 6 位绑定码' });
          return;
        }
        this.setCode(code);
        this.onRedeemPairCode();
      },
      fail: () => {
        this.readingClipboard = false;
        if (!this.closed) this.setData({ errorMsg: '无法读取剪贴板，请手动输入' });
      }
    });
  },

  async onRedeemPairCode() {
    if (this.data.submitting || this.readingClipboard || this.closed) return;
    if (!/^\d{6}$/.test(this.data.pairCode)) {
      this.setData({ errorMsg: '请输入完整的 6 位数字绑定码' });
      return;
    }
    this.setData({ submitting: true, errorMsg: '' });
    try {
      const res = await api.redeemPairCode(this.data.pairCode);
      if (this.closed) return;
      if (!res.familyCode) throw new Error('绑定失败，请重试');
      const app = getApp();
      if (Array.isArray(res.families) && res.families.length && typeof app.setFamilies === 'function') {
        app.setFamilies(res.families, res.familyCode);
      } else {
        app.setFamily(res.familyCode, res.familyName);
      }
      this.openToday(true);
    } catch (err) {
      if (!this.closed) this.setData({ submitting: false, errorMsg: err.message || '绑定失败，请重试' });
    }
  }
});
