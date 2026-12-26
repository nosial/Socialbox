package net.nosial.socialbox.classes.encoding;

import net.nosial.socialbox.classes.encoding.capnp.CapnpMapper;
import net.nosial.socialbox.classes.encoding.capnp.CapnpSchema;
import net.nosial.socialbox.classes.encoding.capnp.CapnpStruct;
import net.nosial.socialbox.classes.encoding.capnp.EnumSchema;
import net.nosial.socialbox.classes.encoding.capnp.FieldSchema;
import net.nosial.socialbox.classes.encoding.capnp.StructSchema;
import net.nosial.socialbox.classes.rpc.RpcMethods;
import net.nosial.socialbox.enums.AuthorStatus;
import net.nosial.socialbox.enums.EventType;
import net.nosial.socialbox.enums.InformationFieldName;
import net.nosial.socialbox.enums.PrivacyState;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.enums.cryptography.Algorithm;
import net.nosial.socialbox.exceptions.CryptographyException;
import net.nosial.socialbox.enums.shareables.MediaType;
import net.nosial.socialbox.objects.Event;
import net.nosial.socialbox.objects.InformationField;
import net.nosial.socialbox.objects.chats.ChatMessageView;
import net.nosial.socialbox.objects.cryptography.TypedKey;
import net.nosial.socialbox.objects.rpc.CapabilityIndex;
import net.nosial.socialbox.objects.shareables.MediaInfo;
import net.nosial.socialbox.objects.sync.SyncRecord;
import net.nosial.socialbox.objects.updates.UpdatePage;
import net.nosial.socialbox.objects.updates.UpdatePush;
import org.capnproto.AnyPointer;
import org.capnproto.MessageBuilder;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class CapnpMapperTest
{
    private static final int MAX = 1 << 20;

    @Test
    public void testEnumsMatchTheSchemas() throws ClassNotFoundException
    {
        Set<EnumSchema> enums = CapnpSchema.get().structs().values().stream().flatMap(struct -> struct.fields().values().stream())
                .map(FieldSchema::enumSchema).filter(Objects::nonNull).filter(schema -> schema.name().startsWith("enums")).collect(Collectors.toSet());
        assertFalse(enums.isEmpty());
        for(EnumSchema schema : enums)
        {
            Class<?> type = Class.forName("net.nosial.socialbox." + schema.name().replace(".capnp:", ".").replace('/', '.'));
            List<String> constants = Stream.of(type.getEnumConstants()).map(constant -> ((Enum<?>) constant).name().replace("_", "").toLowerCase(Locale.ROOT)).toList();
            assertEquals(constants, schema.enumerants().stream().map(name -> name.toLowerCase(Locale.ROOT)).toList(), schema.name());
        }
    }

    @Test
    public void testEnumsAndPresence()
    {
        InformationField field = new InformationField(InformationFieldName.DISPLAY_NAME, "Alice", null);
        InformationField read = Capnp.decode(Capnp.encode(field), InformationField.class, MAX);
        assertEquals(field, read);
        assertNull(read.privacy());

        InformationField first = new InformationField(InformationFieldName.DISPLAY_NAME, "Alice", PrivacyState.PUBLIC);
        assertEquals(PrivacyState.PUBLIC, Capnp.decode(Capnp.encode(first), InformationField.class, MAX).privacy());
    }

    @Test
    public void testBoxedNumbersAndData()
    {
        MediaInfo media = new MediaInfo(MediaType.IMAGE, 0, null, 1500L, null, new byte[]{1, 2, 3});
        MediaInfo read = Capnp.decode(Capnp.encode(media), MediaInfo.class, MAX);
        assertEquals(0, read.width());
        assertNull(read.height());
        assertEquals(1500L, read.durationMs());
        assertNull(read.preview());
        assertArrayEquals(new byte[]{1, 2, 3}, read.placeholder());
    }

    @Test
    public void testTypedKeys()
    {
        byte[] raw = new byte[Algorithm.ML_DSA_65.getPublicKeyLength()];
        raw[0] = 7;
        raw[raw.length - 1] = 9;
        TypedKey key = new TypedKey(Algorithm.ML_DSA_65, raw);
        byte[] encoded = Capnp.encode(key);
        TypedKey read = Capnp.decode(encoded, TypedKey.class, MAX);
        assertEquals(Algorithm.ML_DSA_65, read.algorithm());
        assertArrayEquals(raw, read.raw());
        assertTrue(encoded.length < key.toString().length(), "A key is smaller as bytes than as text");
        assertThrows(CryptographyException.class, () -> Algorithm.parse("ml-dsa-99"));
        assertEquals(Algorithm.ML_DSA_65, Algorithm.parse("ml-dsa-65"));
    }

    @Test
    public void testPlainValues()
    {
        Map<String, Object> data = Map.of("text", "hello", "count", 3L, "flags", List.of(true, false), "ratio", 0.5);
        Event event = new Event(7, EventType.FILES_CHANGED, data, 1234);
        Event read = Capnp.decode(Capnp.encode(event), Event.class, MAX);
        assertEquals(event, read);

        Event empty = new Event(8, EventType.PROFILE_CHANGED, null, 0);
        assertEquals(empty, Capnp.decode(Capnp.encode(empty), Event.class, MAX));
    }

    @Test
    public void testMaps()
    {
        Map<String, Long> reactions = Map.of("+1", 3L, "heart", 1L);
        ChatMessageView view = new ChatMessageView(null, null, null, 5, false, false, true, reactions, 9, false);
        StructSchema struct = CapnpMapper.structOf(ChatMessageView.class);
        MessageBuilder message = new MessageBuilder();
        CapnpMapper.write(view, message.initRoot(struct.factory()));
        ChatMessageView read = CapnpMapper.read(message.getRoot(struct.factory()).asReader(), ChatMessageView.class);
        assertEquals(view, read);

        MessageBuilder claimed = new MessageBuilder();
        CapnpMapper.write(view.withAuthor(AuthorStatus.VERIFIED), claimed.initRoot(struct.factory()));
        assertEquals(view, CapnpMapper.read(claimed.getRoot(struct.factory()).asReader(), ChatMessageView.class));
    }

    @Test
    public void testUnionOfLists()
    {
        SyncRecord record = new SyncRecord(new byte[]{9}, 2, 1, new byte[]{4, 5}, 11);
        UpdatePage page = new UpdatePage("sync", 10, List.of(record), 11, false, false, null, null);
        UpdatePage read = CapnpMapper.<UpdatePush>read(encodePush(page), UpdatePush.class).page();
        assertEquals(1, read.items().size());
        SyncRecord item = (SyncRecord) read.items().getFirst();
        assertArrayEquals(new byte[]{4, 5}, item.value());
        assertEquals(11, item.modseq());

        UpdatePage empty = new UpdatePage("sync", 10, List.of(), 10, false, true, 3L, null);
        UpdatePage readEmpty = CapnpMapper.<UpdatePush>read(encodePush(empty), UpdatePush.class).page();
        assertTrue(readEmpty.items().isEmpty());
        assertEquals(3L, readEmpty.floor());
        assertTrue(readEmpty.reset());
    }

    @Test
    public void testMethodContracts()
    {
        MessageBuilder results = new MessageBuilder();
        Map<String, List<String>> allowed = Map.of("core", List.of("ping", "accountsGetSelf"));
        RpcMethods.writeResults(StandardMethod.SESSIONS_LIST_METHODS, allowed, results.initRoot(AnyPointer.factory));
        AnyPointer.Reader written = results.getRoot(AnyPointer.factory).asReader();
        assertEquals(allowed, RpcMethods.readResults(StandardMethod.SESSIONS_LIST_METHODS, written));

        MessageBuilder params = new MessageBuilder();
        Map<String, Object> subscribe = Map.of("listener", new CapabilityIndex(0), "types", List.of("files"));
        RpcMethods.writeParams(StandardMethod.UPDATES_SUBSCRIBE, subscribe, params.initRoot(AnyPointer.factory));
        Record read = RpcMethods.readParams(StandardMethod.UPDATES_SUBSCRIBE, params.getRoot(AnyPointer.factory).asReader());
        assertEquals("UpdatesSubscribe[listener=CapabilityIndex[index=0], streams=null, types=[files]]", read.toString());
    }

    @Test
    public void testEveryObjectBinds() throws Exception
    {
        int bound = 0;
        for(StructSchema struct : CapnpSchema.get().structs().values())
        {
            String name = struct.name();
            if(!name.startsWith("objects") || name.startsWith("objects/methods/"))
            {
                continue;
            }

            int colon = name.indexOf(':');
            String packageName = name.substring(0, colon).replace(".capnp", "").replace('/', '.');
            String className = "net.nosial.socialbox." + packageName + "." + name.substring(colon + 1).replace('.', '$');
            Class<?> type;
            try
            {
                type = Class.forName(className);
            }
            catch(ClassNotFoundException e)
            {
                // Map entries and specialised generics have no record of their own
                continue;
            }

            if(type.isRecord() && type.getTypeParameters().length == 0)
            {
                assertEquals(struct, CapnpMapper.bind(type).struct(), name);
                bound++;
            }
        }

        assertTrue(bound > 50, "Only " + bound + " records bound");
    }

    private static CapnpStruct.Reader encodePush(UpdatePage page)
    {
        StructSchema struct = CapnpMapper.structOf(UpdatePush.class);
        MessageBuilder message = new MessageBuilder();
        CapnpMapper.write(new UpdatePush(page), message.initRoot(struct.factory()));
        return Capnp.unpack(Capnp.pack(message), MAX).getRoot(struct.factory());
    }
}
