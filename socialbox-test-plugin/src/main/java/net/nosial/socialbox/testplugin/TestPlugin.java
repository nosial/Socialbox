package net.nosial.socialbox.testplugin;

import net.nosial.socialbox.testplugin.reports.Reports;
import net.nosial.socialbox.enums.SessionFlag;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.objects.Challenge;
import net.nosial.socialbox.objects.ChallengeInput;
import net.nosial.socialbox.objects.methods.CoreMethods;
import net.nosial.socialbox.server.classes.Configuration;
import net.nosial.socialbox.server.classes.PluginRegistry;
import net.nosial.socialbox.server.classes.rpc.ChallengeProviders;
import net.nosial.socialbox.server.interfaces.PluginInterface;

public final class TestPlugin implements PluginInterface
{
    public static final String NAME = "test_plugin";
    public static final String REFUSE = "plugin:refuse";
    public static final String REWRITE = "plugin:rewrite";
    public static final String CRASH = "plugin:crash";
    public static final String CRASH_MESSAGE = "test plugin crash secret";
    public static final String UNCHECKED_CLIENT = "plugin-test-unchecked";
    public static final String FLAG_PREFIX = "pluginflag";

    @Override
    public String getName()
    {
        return NAME;
    }

    @Override
    public void load(PluginRegistry registry)
    {
        String greeting = Configuration.getString("plugins." + NAME + ".greeting");
        if(greeting.isEmpty())
        {
            throw new IllegalStateException("plugins." + NAME + ".greeting is not set");
        }

        registry.onMethod(StandardMethod.SETTINGS_ADD_INFORMATION_FIELD, (call, next) ->
        {
            CoreMethods.SettingsAddInformationField parameters = (CoreMethods.SettingsAddInformationField) call.getParameters();
            return switch(parameters.value())
            {
                case REFUSE -> throw new SocialboxException(StandardError.FORBIDDEN, "Refused by the test plugin");
                case REWRITE -> next.proceed(new CoreMethods.SettingsAddInformationField(parameters.field(), greeting, parameters.privacy()));
                case CRASH -> throw new IllegalStateException(CRASH_MESSAGE);
                default -> next.proceed();
            };
        });

        for(StandardMethod method : StandardMethod.values())
        {
            if(method != StandardMethod.PING)
            {
                registry.onMethodUnchecked(method, (call, next) ->
                {
                    if(UNCHECKED_CLIENT.equals(call.getContext().getSession().getClientName()))
                    {
                        throw new SocialboxException(StandardError.FORBIDDEN, "Refused by the test plugin before the standard checks");
                    }

                    return next.proceed();
                });
            }
        }

        Reports.register(registry);
        MaliciousBehaviours.register(registry);
        RegistrationChallenges.register(registry);

        registry.onSessionFlags((hello, account, registering, flags) ->
        {
            if(registering && account.username().startsWith(FLAG_PREFIX))
            {
                flags.add(SessionFlag.SET_FIRST_NAME);
            }
        });

        registry.provideChallenge(SessionFlag.SET_FIRST_NAME, (session, flag) ->
        {
            Challenge standard = ChallengeProviders.describe(session, flag);
            ChallengeInput input = standard.input();
            return new Challenge(flag, standard.method(), standard.parameters(), standard.optional(), new ChallengeInput(input.type(),
                    input.parameter(), input.length(), input.contentType(), greeting));
        });
    }
}
