package net.nosial.socialbox.enums;

import net.nosial.socialbox.interfaces.NamedEnumInterface;

public enum SessionFlag implements NamedEnumInterface
{
    /**
     * The session registers a new account and has registration steps left.
     */
    REGISTRATION_REQUIRED(Category.STATE, null, null, InputType.NONE, null),

    /**
     * The session signs in to an existing account and has second factor steps left.
     */
    AUTHENTICATION_REQUIRED(Category.STATE, null, null, InputType.NONE, null),

    /**
     * The session is rate limited.
     */
    RATE_LIMITED(Category.STATE, null, null, InputType.NONE, null),

    /**
     * Set a password, required in addition to the key when creating sessions.
     */
    SET_PASSWORD(Category.REGISTRATION, StandardMethod.SETTINGS_SET_PASSWORD, null, InputType.PASSWORD, "password"),

    /**
     * Set up a one-time password app, required in addition to the key when creating sessions.
     */
    SET_OTP(Category.REGISTRATION, StandardMethod.SETTINGS_SET_OTP, null, InputType.NONE, null),

    /**
     * Set a display name.
     */
    SET_DISPLAY_NAME(Category.REGISTRATION, StandardMethod.SETTINGS_ADD_INFORMATION_FIELD, InformationFieldName.DISPLAY_NAME, InputType.TEXT, "value"),

    /**
     * Set a first name.
     */
    SET_FIRST_NAME(Category.REGISTRATION, StandardMethod.SETTINGS_ADD_INFORMATION_FIELD, InformationFieldName.FIRST_NAME, InputType.TEXT, "value"),

    /**
     * Set a middle name.
     */
    SET_MIDDLE_NAME(Category.REGISTRATION, StandardMethod.SETTINGS_ADD_INFORMATION_FIELD, InformationFieldName.MIDDLE_NAME, InputType.TEXT, "value"),

    /**
     * Set a last name.
     */
    SET_LAST_NAME(Category.REGISTRATION, StandardMethod.SETTINGS_ADD_INFORMATION_FIELD, InformationFieldName.LAST_NAME, InputType.TEXT, "value"),

    /**
     * Set an email address.
     */
    SET_EMAIL(Category.REGISTRATION, StandardMethod.SETTINGS_ADD_INFORMATION_FIELD, InformationFieldName.EMAIL_ADDRESS, InputType.TEXT, "value"),

    /**
     * Set a phone number.
     */
    SET_PHONE(Category.REGISTRATION, StandardMethod.SETTINGS_ADD_INFORMATION_FIELD, InformationFieldName.PHONE_NUMBER, InputType.TEXT, "value"),

    /**
     * Set a birthday.
     */
    SET_BIRTHDAY(Category.REGISTRATION, StandardMethod.SETTINGS_ADD_INFORMATION_FIELD, InformationFieldName.BIRTHDAY, InputType.TEXT, "value"),

    /**
     * Set a website URL.
     */
    SET_URL(Category.REGISTRATION, StandardMethod.SETTINGS_ADD_INFORMATION_FIELD, InformationFieldName.URL, InputType.TEXT, "value"),

    /**
     * Accept the privacy policy (readable through getPrivacyPolicy).
     */
    VER_PRIVACY_POLICY(Category.REGISTRATION, StandardMethod.DOCUMENTS_ACCEPT_PRIVACY_POLICY, null, InputType.NONE, null),

    /**
     * Accept the terms of service (readable through getTermsOfService).
     */
    VER_TERMS_OF_SERVICE(Category.REGISTRATION, StandardMethod.DOCUMENTS_ACCEPT_TERMS_OF_SERVICE, null, InputType.NONE, null),

    /**
     * Accept the community guidelines (readable through getCommunityGuidelines).
     */
    VER_COMMUNITY_GUIDELINES(Category.REGISTRATION, StandardMethod.DOCUMENTS_ACCEPT_COMMUNITY_GUIDELINES, null, InputType.NONE, null),

    /**
     * Verify an email address (reserved, no standard implementation yet).
     */
    VER_EMAIL(Category.REGISTRATION, null, null, InputType.TEXT, "code"),

    /**
     * Verify a phone number by SMS (reserved, no standard implementation yet).
     */
    VER_SMS(Category.REGISTRATION, null, null, InputType.TEXT, "code"),

    /**
     * Verify a phone number by call (reserved, no standard implementation yet).
     */
    VER_PHONE_CALL(Category.REGISTRATION, null, null, InputType.TEXT, "code"),

    /**
     * Solve an image captcha (reserved). A provider supplies an {@code image/png} URL to display next to the input.
     */
    VER_IMAGE_CAPTCHA(Category.REGISTRATION, null, null, InputType.TEXT, "answer"),

    /**
     * Solve a text captcha (reserved).
     */
    VER_TEXT_CAPTCHA(Category.REGISTRATION, null, null, InputType.TEXT, "answer"),

    /**
     * Complete a verification on an external web page (reserved). A provider supplies a {@code text/html} URL that
     * the client opens in a browser.
     */
    VER_EXTERNAL_URL(Category.REGISTRATION, null, null, InputType.NONE, null),

    /**
     * Enter the account password (second factor).
     */
    VER_PASSWORD(Category.AUTHENTICATION, StandardMethod.VERIFICATION_AUTHENTICATE_PASSWORD, null, InputType.PASSWORD,
            "password"),

    /**
     * Enter a one-time password from the authenticator app (second factor).
     */
    VER_OTP(Category.AUTHENTICATION, StandardMethod.VERIFICATION_AUTHENTICATE_OTP, null, InputType.OTP, "code"),

    /**
     * The device works briefly (a proof of work the server checks in microseconds), which servers under pressure ask of
     * new accounts so they cannot be made in bulk. Clients answer it without asking the user.
     */
    VER_PROOF_OF_WORK(Category.REGISTRATION, StandardMethod.VERIFICATION_SOLVE_PROOF_OF_WORK, null, InputType.NONE, "solution"),

    /**
     * Authentication step that adds the current session to the user's account.
     */
    LOG_SESSION(Category.AUTHENTICATION, StandardMethod.ACCOUNTS_APPEND_LOG, null, InputType.NONE, "entries"),

    /**
     * Registration session flag for importing an account log during account migration.
     * Indicates that the associated standard account import method is used to bring
     * the account's history to this server.
     */
    LOG_IMPORT(Category.REGISTRATION, StandardMethod.ACCOUNTS_IMPORT_LOG, null, InputType.NONE, "entries"),

    /**
     * Enter an invitation code, which a server with registration off asks of whoever it admits. It comes before every
     * other step, and the registration does not hold the username until it is answered.
     */
    VER_INVITATION(Category.REGISTRATION, StandardMethod.VERIFICATION_ANSWER_INVITATION, null, InputType.TEXT, "code");

    private final Category category;
    private final StandardMethod method;
    private final InformationFieldName field;
    private final InputType inputType;
    private final String parameter;

    /**
     * Constructs a new instance of SessionFlag with the specified properties.
     *
     * @param category The category that the session flag belongs to, which represents the scope of its function.
     * @param method The standard method associated with this session flag, indicating how the step is completed.
     * @param field The information field that this flag sets, if applicable.
     * @param inputType The type of input expected from the user to handle the step associated with this flag.
     * @param parameter The method parameter that will receive the user's input, if applicable.
     */
    SessionFlag(Category category, StandardMethod method, InformationFieldName field, InputType inputType, String parameter)
    {
        this.category = category;
        this.method = method;
        this.field = field;
        this.inputType = inputType;
        this.parameter = parameter;
    }

    /**
     * Returns whether the flag is a step the client has to complete.
     *
     * @return True for registration and authentication steps.
     */
    public boolean isChallenge()
    {
        return this.category != Category.STATE;
    }

    /**
     * Returns the method that completes the step, or null for reserved steps without a standard method.
     *
     * @return The method or null.
     */
    public StandardMethod getMethod()
    {
        return this.method;
    }

    /**
     * Returns the information field the step sets, if any.
     *
     * @return The information field or null.
     */
    public InformationFieldName getField()
    {
        return this.field;
    }

    /**
     * Returns the type of input the step expects.
     *
     * @return The input type.
     */
    public InputType getInputType()
    {
        return this.inputType;
    }

    /**
     * Returns the method parameter that receives the user's input, if any.
     *
     * @return The parameter name or null.
     */
    public String getParameter()
    {
        return this.parameter;
    }

    /**
     * Categories of session flags.
     */
    private enum Category
    {
        STATE,
        REGISTRATION,
        AUTHENTICATION
    }
}
