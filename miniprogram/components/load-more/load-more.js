Component({
  properties: {
    loading: {
      type: Boolean,
      value: false,
    },
    finished: {
      type: Boolean,
      value: false,
    },
    error: {
      type: Boolean,
      value: false,
    },
  },
  methods: {
    onRetry() {
      this.triggerEvent('retry');
    },
    onMore() {
      this.triggerEvent('more');
    },
  },
});
