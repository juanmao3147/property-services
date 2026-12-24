Component({
  properties: {
    icon: {
      type: String,
      value: '📭',
    },
    title: {
      type: String,
      value: '暂无内容',
    },
    desc: {
      type: String,
      value: '',
    },
    action: {
      type: String,
      value: '',
    },
  },
  methods: {
    onAction() {
      this.triggerEvent('action');
    },
  },
});
