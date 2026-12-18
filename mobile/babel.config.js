const nativewindBabel = require('nativewind/babel');

module.exports = function (api) {
  api.cache(true);
  return {
    presets: [
      [
        'babel-preset-expo',
        {
          jsxImportSource: 'nativewind',
        },
      ],
      function nativewindBabelWithoutWorklets() {
        const nwPreset = nativewindBabel();
        return {
          ...nwPreset,
          plugins: (nwPreset.plugins || []).filter(
            (plugin) => plugin !== 'react-native-worklets/plugin'
          ),
        };
      },
    ],
    plugins: ['react-native-reanimated/plugin'],
  };
};
