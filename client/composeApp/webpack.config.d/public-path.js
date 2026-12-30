// Use explicit relative publicPath so subpath deployments (e.g. /passerelle/demo/)
// and proxied/blob preview shells never fail on webpack's automatic publicPath detection.
config.output = config.output || {};
config.output.publicPath = './';
