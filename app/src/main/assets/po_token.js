/*
 * Playback token (PO token) helpers for Nontoon's hidden WebView.
 *
 * The BotGuard helpers below (loadBotGuard, snapshot, runBotGuard, createPoTokenMinter, obtainPoToken) are taken
 * from PipePipe (https://github.com/InfinityLoop1308/PipePipeClient, app/src/main/assets/sabr_po_token.js),
 * GPL-3.0. The bridge entry points at the end are Nontoon's own.
 *
 * The WebView loads no network resources: the app fetches the challenge and the integrity token itself and
 * passes them in; this page only runs the site's challenge script and mints tokens.
 */
/* global NontoonPoToken */

function loadBotGuard(root, challengeData, onReady, onError) {
  var intervalId;
  var finished = false;

  function fail(error) {
    if (finished) {
      return;
    }
    finished = true;
    if (intervalId) {
      clearInterval(intervalId);
    }
    onError(error);
  }

  try {
    root.vm = root[challengeData.globalName];
    root.program = challengeData.program;
    root.vmFunctions = {};
    root.syncSnapshotFunction = null;

    if (!root.vm) {
      throw new Error("[BotGuardClient]: VM not found in the global object");
    }
    if (!root.vm.a) {
      throw new Error("[BotGuardClient]: Could not load program");
    }

    var vmFunctionsCallback = function (
      asyncSnapshotFunction,
      shutdownFunction,
      passEventFunction,
      checkCameraFunction
    ) {
      root.vmFunctions = {
        asyncSnapshotFunction: asyncSnapshotFunction,
        shutdownFunction: shutdownFunction,
        passEventFunction: passEventFunction,
        checkCameraFunction: checkCameraFunction,
      };
    };

    var noOp = function () {};
    var loggerFunctions = [noOp, noOp, noOp, noOp, noOp];

    root.syncSnapshotFunction = root.vm.a(
      root.program,
      vmFunctionsCallback,
      true,
      root.userInteractionElement,
      noOp,
      [[], []],
      undefined,
      false,
      loggerFunctions
    )[0];

    root._botGuardPolls = 0;
    intervalId = setInterval(function () {
      if (root.vmFunctions.asyncSnapshotFunction) {
        finished = true;
        clearInterval(intervalId);
        onReady(root);
        return;
      }
      if (root._botGuardPolls >= 10000) {
        fail(new Error("asyncSnapshotFunction is null even after 10 seconds"));
        return;
      }
      root._botGuardPolls = (root._botGuardPolls || 0) + 1;
    }, 1);
  } catch (error) {
    fail(error);
  }
}

function snapshot(root, args, onSuccess, onError) {
  try {
    if (!root.vmFunctions.asyncSnapshotFunction) {
      throw new Error("[BotGuardClient]: Async snapshot function not found");
    }

    root.vmFunctions.asyncSnapshotFunction(
      function (response) {
        onSuccess(response);
      },
      [
        args.contentBinding,
        args.signedTimestamp,
        args.webPoSignalOutput,
        args.skipPrivacyBuffer,
      ]
    );
  } catch (error) {
    onError(error);
  }
}

function runBotGuard(challengeData, onSuccess, onError) {
  var root = this;
  try {
    var interpreterJavascript =
      challengeData.interpreterJavascript
        .privateDoNotAccessOrElseSafeScriptWrappedValue;

    if (!interpreterJavascript) {
      throw new Error("Could not load VM");
    }

    new Function(interpreterJavascript)();

    var webPoSignalOutput = [];
    loadBotGuard(
      root,
      {
        globalName: challengeData.globalName,
        globalObj: root,
        program: challengeData.program,
      },
      function (botguard) {
        snapshot(
          botguard,
          { webPoSignalOutput: webPoSignalOutput },
          function (botguardResponse) {
            onSuccess({
              webPoSignalOutput: webPoSignalOutput,
              botguardResponse: botguardResponse,
            });
          },
          onError
        );
      },
      onError
    );
  } catch (error) {
    onError(error);
  }
}

function createPoTokenMinter(webPoSignalOutput, integrityToken) {
  var getMinter = webPoSignalOutput[0];

  if (!getMinter) {
    throw new Error("PMD:Undefined");
  }

  var mintCallback = getMinter(integrityToken);

  if (!(mintCallback instanceof Function)) {
    throw new Error("APF:Failed");
  }

  return mintCallback;
}

function obtainPoToken(mintCallback, identifier) {
  var result = mintCallback(identifier);

  if (!result) {
    throw new Error("YNJ:Undefined");
  }

  if (!(result instanceof Uint8Array)) {
    throw new Error("ODM:Invalid");
  }

  return result;
}


function nontoonError(error) {
  return String(error) + "\n" + (error && error.stack ? error.stack : "");
}

function nontoonRunBotGuard(eventId, challengeData) {
  try {
    window.yt = window.yt || {};
    window.yt.config_ = window.yt.config_ || {};
    window.yt.config_.EVENT_ID = eventId;
    runBotGuard(
      challengeData,
      function (result) {
        window.__nontoonSignal = result.webPoSignalOutput;
        NontoonPoToken.onBotGuard(result.botguardResponse);
      },
      function (error) { NontoonPoToken.onError(nontoonError(error)); }
    );
  } catch (error) {
    NontoonPoToken.onError(nontoonError(error));
  }
}

function nontoonCreateMinter(integrityToken) {
  try {
    if (!window.__nontoonSignal) throw new Error("WebPO signal output is missing");
    window.__nontoonMinter = createPoTokenMinter(window.__nontoonSignal, integrityToken);
    NontoonPoToken.onMinterReady();
  } catch (error) {
    NontoonPoToken.onError(nontoonError(error));
  }
}

function nontoonMint(identifier, identifierU8) {
  try {
    if (!window.__nontoonMinter) throw new Error("Minter is not ready");
    var token = obtainPoToken(window.__nontoonMinter, identifierU8);
    NontoonPoToken.onToken(identifier, Array.prototype.join.call(token, ","));
  } catch (error) {
    NontoonPoToken.onTokenError(identifier, nontoonError(error));
  }
}
