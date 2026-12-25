import {
  EmptySerializersModule991ju6pz9b79 as EmptySerializersModule,
  Decoder23nde051s631g as Decoder,
  CompositeDecoder2tzm7wpwkr0og as CompositeDecoder,
  SerializerFactory1qv9hivitncuv as SerializerFactory,
  serializer1x79l67jvwntn as serializer,
  InlinePrimitiveDescriptor3i6ccn1a4fw94 as InlinePrimitiveDescriptor,
  SEALED_getInstance2brzxtciy6zxg as SEALED_getInstance,
  buildSerialDescriptor2873qmkp8r2ib as buildSerialDescriptor,
  KSerializerzf77vz1967fq as KSerializer,
  MapSerializer11kmegt3g5c1g as MapSerializer,
  SerialDescriptor2pelqekb5ic3a as SerialDescriptor,
  ListSerializer1hxuk9dx5n9du as ListSerializer,
  STRING_getInstance2md3nu8ka1da4 as STRING_getInstance,
  ENUM_getInstance3qjro8veu1n4s as ENUM_getInstance,
  PrimitiveSerialDescriptor3egfp53lutxj2 as PrimitiveSerialDescriptor,
  serializer2lw83vwvpnyms as serializer_0,
  get_isNullable36pbikm8xb7bz as get_isNullable,
  get_isInline5x26qrhi9qs6 as get_isInline,
  get_annotationshjxdbdcl8kmv as get_annotations,
  Encoderqvmrpqtq8hnu as Encoder,
  CompositeEncoderknecpkexzn3v as CompositeEncoder,
  ElementMarker33ojvsajwmzts as ElementMarker,
  SerializationExceptioneqrdve3ts2n9 as SerializationException,
  SerializationException_init_$Init$2xy772o85qyhy as SerializationException_init_$Init$,
  CLASS_getInstanceycyg9nehd7tt as CLASS_getInstance,
  LIST_getInstance31r89469rgwkw as LIST_getInstance,
  SealedClassSerializeriwipiibk55zc as SealedClassSerializer,
  jsonCachedSerialNameslxufy2gu43jt as jsonCachedSerialNames,
  ENUMlmq49cvwy4ow as ENUM,
  PrimitiveKindndgbuh6is7ze as PrimitiveKind,
  PolymorphicKindla9gurooefwb as PolymorphicKind,
  CONTEXTUAL_getInstance3iftz58z4hzud as CONTEXTUAL_getInstance,
  MAP_getInstance242ky2ofgg8p5 as MAP_getInstance,
  contextual3hpp1gupsu4al as contextual,
  SerializersModuleCollector3dddz14wd7brg as SerializersModuleCollector,
  AbstractDecoder35guh02ubh2hm as AbstractDecoder,
  AbstractPolymorphicSerializer1ccxwp48nfy58 as AbstractPolymorphicSerializer,
  DeserializationStrategy1z3z5pj9f7zc8 as DeserializationStrategy,
  findPolymorphicSerializer1nm87hvemahcj as findPolymorphicSerializer,
  MissingFieldException24tqif29emcmi as MissingFieldException,
  AbstractEncoder2gxtu3xmy3f8j as AbstractEncoder,
  OBJECT_getInstanceoefnxtom5aro as OBJECT_getInstance,
  findPolymorphicSerializerk638ixyjovk5 as findPolymorphicSerializer_0,
  SerializationStrategyh6ouydnm6hci as SerializationStrategy,
  serializer3ikrxnm8b29d6 as serializer_1,
  serializer36584sjyg5661 as serializer_2,
  serializer1q7c5q67ysppr as serializer_3,
  NamedValueDecoderzk26ztf92xbq as NamedValueDecoder,
  getContextualDescriptor2n1gf3b895yb8 as getContextualDescriptor,
} from './kotlinx-serialization-kotlinx-serialization-core.mjs';
import {
  protoOf180f3jzyo7rfj as protoOf,
  initMetadataForObject1cxne3s9w65el as initMetadataForObject,
  VOID7hggqo3abtya as VOID,
  Unit_instanceat14thlj150z as Unit_instance,
  initMetadataForClassbxx6q50dy2s7 as initMetadataForClass,
  toString1pkumu07cwy4m as toString,
  IllegalArgumentException_init_$Create$sfel9vrfa7w2 as IllegalArgumentException_init_$Create$,
  charSequenceLength3278n89t01tmv as charSequenceLength,
  charSequenceGet1vxk1y5n17t1z as charSequenceGet,
  _Char___init__impl__6a9atx367vrx0avsvbg as _Char___init__impl__6a9atx,
  equals2au1ep9vhcato as equals,
  toString30pk9tzaqopn as toString_0,
  Enum3alwj03lh1n41 as Enum,
  initMetadataForInterface1egvbzx539z91 as initMetadataForInterface,
  initMetadataForCompanion1wyw17z38v6ac as initMetadataForCompanion,
  StringBuilder_init_$Create$zzhi687lupah as StringBuilder_init_$Create$,
  hashCodeq5arwsb9dgti as hashCode,
  joinToString1cxrrlmo0chqs as joinToString,
  THROW_CCE2g6jy02ryeudk as THROW_CCE,
  KtMap140uvy3s5zad8 as KtMap,
  KtList3hktaavzmj137 as KtList,
  toDoubleOrNullkxwozihadygj as toDoubleOrNull,
  getKClassFromExpression3vpejubogshaw as getKClassFromExpression,
  getBooleanHashCode1bbj3u6b3v0a7 as getBooleanHashCode,
  getStringHashCode26igk1bx568vk as getStringHashCode,
  NumberFormatException_init_$Create$22b1m03hjdq4h as NumberFormatException_init_$Create$,
  numberRangeToNumber25vse2rgp6rs8 as numberRangeToNumber,
  ClosedRangehokgr73im9z3 as ClosedRange,
  isInterface3d6p8outrmvmk as isInterface,
  contains2c50nlxg7en7o as contains,
  toDouble1kn912gjoizjp as toDouble,
  StringCompanionObject_instance1kavzb69ik84p as StringCompanionObject_instance,
  noWhenBranchMatchedException2a6r7ubxgky5j as noWhenBranchMatchedException,
  toLongOrNullutqivezb0wx1 as toLongOrNull,
  toULongOrNullojoyxi0i9tgj as toULongOrNull,
  ULong3f9k7s38t3rfp as ULong,
  Companion_getInstance2r8lbbjwejmb0 as Companion_getInstance,
  _ULong___get_data__impl__fggpzb77rs34yu2akv as _ULong___get_data__impl__fggpzb,
  toBooleanStrictOrNull2j0md398tkvbj as toBooleanStrictOrNull,
  IllegalStateException_init_$Create$1nm9y6jd3c9iy as IllegalStateException_init_$Create$,
  lazy2hsh8ze7j6ikd as lazy,
  KProperty1ca4yb4wlo496 as KProperty1,
  getPropertyCallableRef1ajb9in178r5r as getPropertyCallableRef,
  toLongw1zpgk99d84b as toLong,
  _UInt___init__impl__l7qpdl2x2ja0qtrydmg as _UInt___init__impl__l7qpdl,
  UInt__toString_impl_dbgl21zkdo3skdvztx as UInt__toString_impl_dbgl21,
  _ULong___init__impl__c78o9k1neui78jb9mlg as _ULong___init__impl__c78o9k,
  ULong__toString_impl_f9au7k260qy52yi92xo as ULong__toString_impl_f9au7k,
  _UByte___init__impl__g9hnc43i8t7wecfr79w as _UByte___init__impl__g9hnc4,
  UByte__toString_impl_v72jg3ruswpcjtpyk as UByte__toString_impl_v72jg,
  _UShort___init__impl__jigrne18f2wrm3i4dpy as _UShort___init__impl__jigrne,
  UShort__toString_impl_edaoee32kikxrf4p0yn as UShort__toString_impl_edaoee,
  captureStack1fzi4aczwc4hg as captureStack,
  charSequenceSubSequence1iwpdba8s3jc7 as charSequenceSubSequence,
  coerceAtLeast2bkz8m9ik7hep as coerceAtLeast,
  coerceAtMost322komnqp70ag as coerceAtMost,
  LinkedHashMap_init_$Create$2gfxg59gogbfz as LinkedHashMap_init_$Create$,
  ArrayList_init_$Create$2rimpp4x9tjd3 as ArrayList_init_$Create$,
  singleOrNullrknfaxokm1sl as singleOrNull,
  emptyMapr06gerzljqtm as emptyMap,
  getValue48kllevslyh6 as getValue,
  fillArrayVali8eppxapiek4 as fillArrayVal,
  copyOf2ng0t8oizk6it as copyOf,
  copyOf3rutauicler23 as copyOf_0,
  DeepRecursiveFunction3r49v8igsve1g as DeepRecursiveFunction,
  invoke246lvi6tzooz1 as invoke,
  CoroutineImpl2sn3kjnwmfr10 as CoroutineImpl,
  DeepRecursiveScope1pqaydvh4vdcu as DeepRecursiveScope,
  Unitkvevlwgzwiuc as Unit,
  get_COROUTINE_SUSPENDED3ujt3p13qm4iy as get_COROUTINE_SUSPENDED,
  initMetadataForLambda3af3he42mmnh as initMetadataForLambda,
  initMetadataForCoroutine1i7lbatuf5bnt as initMetadataForCoroutine,
  getKClass1s3j9wy1cofik as getKClass,
  ensureNotNull1e947j3ixpazm as ensureNotNull,
  substringBefore3n7kj60w69hju as substringBefore,
  removeSuffix3d61x5lsuvuho as removeSuffix,
  substringAfter1hku067gwr5ve as substringAfter,
  contains3ue2qo8xhmpf1 as contains_0,
  plus17rl43at52ays as plus,
  IllegalArgumentException2asla15b5jaob as IllegalArgumentException,
  isFinite1tx0gn65nl9tj as isFinite,
  isFinite2t9l5a275mxm6 as isFinite_0,
  toUInt21lx0mz8wkp7c as toUInt,
  _UInt___get_data__impl__f0vqqw1wfqgh301wggv as _UInt___get_data__impl__f0vqqw,
  toULong266mnyksbttkw as toULong,
  toUByteh6p4wmqswkrs as toUByte,
  _UByte___get_data__impl__jof9qr1jhbnu489etgz as _UByte___get_data__impl__jof9qr,
  toUShort7yqspfnhrot4 as toUShort,
  _UShort___get_data__impl__g02453buibbzrpmeid as _UShort___get_data__impl__g0245,
  objectCreate1ve4bgxiu4x98 as objectCreate,
  toString14fd7g605f91p as toString_1,
  Companion_getInstance316n37o3eume as Companion_getInstance_0,
  Companion_getInstance16xypb6k4bny3 as Companion_getInstance_1,
  Companion_getInstance3956vha054dts as Companion_getInstance_2,
  setOf45ia9pnfhe90 as setOf,
  Char__toInt_impl_vasixd17daqndsyg0ov as Char__toInt_impl_vasixd,
  numberToChar93r9buh19yek as numberToChar,
  equals2v6cggk171b6e as equals_0,
  startsWith26w8qjqapeeq6 as startsWith,
  toByte4i43936u611k as toByte,
  toShort36kaw0zjdq3ex as toShort,
  single29ec4rh52687r as single,
  Char19o2r8palgjof as Char,
  emptySetcxexqki71qfa as emptySet,
  plus1ogy4liedzq5j as plus_0,
  toInt2q8uldh7sc951 as toInt,
  toList3jhuyej2anx2q as toList,
  enumEntries20mr21zbe3az4 as enumEntries,
  last1vo29oleiqj36 as last,
  removeLast3759euu1xvfa3 as removeLast,
  lastIndexOf2d52xhix5ymjr as lastIndexOf,
  Long2qws0ah9gnpki as Long,
  Char__minus_impl_a2frrh15zl6plytfjgc as Char__minus_impl_a2frrh,
  numberToLong1a4cndvg6c52s as numberToLong,
  charArray2ujmm1qusno00 as charArray,
  indexOfwa4w6635jewi as indexOf,
  indexOf1xbs558u7wr52 as indexOf_0,
  StringBuilder_init_$Create$1ckbfpj83l95o as StringBuilder_init_$Create$_0,
  HashMap_init_$Create$3l32t8ezheps1 as HashMap_init_$Create$,
} from './kotlin-kotlin-stdlib.mjs';
//region block: imports
var imul = Math.imul;
//endregion
//region block: pre-declaration
initMetadataForClass(Json, 'Json');
initMetadataForObject(Default, 'Default', VOID, Json);
initMetadataForClass(JsonBuilder, 'JsonBuilder');
initMetadataForClass(JsonImpl, 'JsonImpl', VOID, Json);
initMetadataForClass(JsonClassDiscriminator, 'JsonClassDiscriminator');
initMetadataForClass(JsonNames, 'JsonNames');
initMetadataForClass(JsonConfiguration, 'JsonConfiguration');
initMetadataForClass(ClassDiscriminatorMode, 'ClassDiscriminatorMode', VOID, Enum);
initMetadataForInterface(JsonDecoder, 'JsonDecoder', VOID, VOID, [Decoder, CompositeDecoder]);
initMetadataForCompanion(Companion);
initMetadataForClass(JsonElement, 'JsonElement', VOID, VOID, VOID, VOID, VOID, {0: JsonElementSerializer_getInstance});
initMetadataForClass(JsonObject, 'JsonObject', VOID, JsonElement, [JsonElement, KtMap], VOID, VOID, {0: JsonObjectSerializer_getInstance});
initMetadataForCompanion(Companion_0);
initMetadataForCompanion(Companion_1);
initMetadataForClass(JsonArray, 'JsonArray', VOID, JsonElement, [JsonElement, KtList], VOID, VOID, {0: JsonArraySerializer_getInstance});
initMetadataForCompanion(Companion_2);
initMetadataForClass(JsonPrimitive, 'JsonPrimitive', VOID, JsonElement, VOID, VOID, VOID, {0: JsonPrimitiveSerializer_getInstance});
initMetadataForObject(JsonNull, 'JsonNull', VOID, JsonPrimitive, [JsonPrimitive, SerializerFactory], VOID, VOID, {0: JsonNullSerializer_getInstance});
initMetadataForClass(JsonLiteral, 'JsonLiteral', VOID, JsonPrimitive);
initMetadataForObject(JsonElementSerializer, 'JsonElementSerializer', VOID, VOID, [KSerializer]);
initMetadataForObject(JsonObjectDescriptor, 'JsonObjectDescriptor', VOID, VOID, [SerialDescriptor]);
initMetadataForObject(JsonObjectSerializer, 'JsonObjectSerializer', VOID, VOID, [KSerializer]);
initMetadataForObject(JsonArrayDescriptor, 'JsonArrayDescriptor', VOID, VOID, [SerialDescriptor]);
initMetadataForObject(JsonArraySerializer, 'JsonArraySerializer', VOID, VOID, [KSerializer]);
initMetadataForObject(JsonPrimitiveSerializer, 'JsonPrimitiveSerializer', VOID, VOID, [KSerializer]);
initMetadataForObject(JsonNullSerializer, 'JsonNullSerializer', VOID, VOID, [KSerializer]);
initMetadataForObject(JsonLiteralSerializer, 'JsonLiteralSerializer', VOID, VOID, [KSerializer]);
initMetadataForClass(defer$1, VOID, VOID, VOID, [SerialDescriptor]);
initMetadataForInterface(JsonEncoder, 'JsonEncoder', VOID, VOID, [Encoder, CompositeEncoder]);
initMetadataForClass(Composer, 'Composer');
initMetadataForClass(ComposerForUnsignedNumbers, 'ComposerForUnsignedNumbers', VOID, Composer);
initMetadataForClass(ComposerForUnquotedLiterals, 'ComposerForUnquotedLiterals', VOID, Composer);
initMetadataForClass(ComposerWithPrettyPrint, 'ComposerWithPrettyPrint', VOID, Composer);
initMetadataForClass(JsonElementMarker, 'JsonElementMarker');
initMetadataForClass(JsonException, 'JsonException', VOID, SerializationException);
initMetadataForClass(JsonEncodingException, 'JsonEncodingException', VOID, JsonException);
initMetadataForClass(JsonDecodingException, 'JsonDecodingException', VOID, JsonException);
initMetadataForObject(Tombstone, 'Tombstone');
initMetadataForClass(JsonPath, 'JsonPath', JsonPath);
initMetadataForLambda(JsonTreeReader$readDeepRecursive$slambda, CoroutineImpl, VOID, [2]);
initMetadataForCoroutine($readObjectCOROUTINE$0, CoroutineImpl);
initMetadataForClass(JsonTreeReader, 'JsonTreeReader', VOID, VOID, VOID, [0]);
initMetadataForClass(PolymorphismValidator, 'PolymorphismValidator', VOID, VOID, [SerializersModuleCollector]);
initMetadataForClass(Key, 'Key', Key);
initMetadataForClass(DescriptorSchemaCache, 'DescriptorSchemaCache', DescriptorSchemaCache);
initMetadataForClass(DiscriminatorHolder, 'DiscriminatorHolder');
initMetadataForClass(StreamingJsonDecoder, 'StreamingJsonDecoder', VOID, AbstractDecoder, [JsonDecoder, AbstractDecoder]);
initMetadataForClass(JsonDecoderForUnsignedTypes, 'JsonDecoderForUnsignedTypes', VOID, AbstractDecoder);
initMetadataForClass(StreamingJsonEncoder, 'StreamingJsonEncoder', VOID, AbstractEncoder, [JsonEncoder, AbstractEncoder]);
initMetadataForClass(AbstractJsonTreeDecoder, 'AbstractJsonTreeDecoder', VOID, NamedValueDecoder, [NamedValueDecoder, JsonDecoder]);
initMetadataForClass(JsonTreeDecoder, 'JsonTreeDecoder', VOID, AbstractJsonTreeDecoder);
initMetadataForClass(JsonTreeListDecoder, 'JsonTreeListDecoder', VOID, AbstractJsonTreeDecoder);
initMetadataForClass(JsonPrimitiveDecoder, 'JsonPrimitiveDecoder', VOID, AbstractJsonTreeDecoder);
initMetadataForClass(JsonTreeMapDecoder, 'JsonTreeMapDecoder', VOID, JsonTreeDecoder);
initMetadataForClass(WriteMode, 'WriteMode', VOID, Enum);
initMetadataForClass(AbstractJsonLexer, 'AbstractJsonLexer');
initMetadataForObject(CharMappings, 'CharMappings');
initMetadataForClass(StringJsonLexer, 'StringJsonLexer', VOID, AbstractJsonLexer);
initMetadataForClass(StringJsonLexerWithComments, 'StringJsonLexerWithComments', VOID, StringJsonLexer);
initMetadataForClass(JsonToStringWriter, 'JsonToStringWriter', JsonToStringWriter);
//endregion
function Default() {
  Default_instance = this;
  Json.call(this, new JsonConfiguration(), EmptySerializersModule());
}
var Default_instance;
function Default_getInstance() {
  if (Default_instance == null)
    new Default();
  return Default_instance;
}
function Json(configuration, serializersModule) {
  Default_getInstance();
  this.o14_1 = configuration;
  this.p14_1 = serializersModule;
  this.q14_1 = new DescriptorSchemaCache();
}
protoOf(Json).zo = function () {
  return this.p14_1;
};
protoOf(Json).r14 = function (serializer, value) {
  var result = new JsonToStringWriter();
  try {
    encodeByWriter(this, result, serializer, value);
    return result.toString();
  }finally {
    result.v14();
  }
};
protoOf(Json).s14 = function (deserializer, string) {
  var lexer = StringJsonLexer_0(this, string);
  var input = new StreamingJsonDecoder(this, WriteMode_OBJ_getInstance(), lexer, deserializer.nl(), null);
  var result = input.jo(deserializer);
  lexer.i15();
  return result;
};
protoOf(Json).t14 = function (string) {
  return this.s14(JsonElementSerializer_getInstance(), string);
};
function Json_0(from, builderAction) {
  from = from === VOID ? Default_getInstance() : from;
  var builder = new JsonBuilder(from);
  builderAction(builder);
  var conf = builder.b16();
  return new JsonImpl(conf, builder.a16_1);
}
function JsonBuilder(json) {
  this.j15_1 = json.o14_1.c16_1;
  this.k15_1 = json.o14_1.h16_1;
  this.l15_1 = json.o14_1.d16_1;
  this.m15_1 = json.o14_1.e16_1;
  this.n15_1 = json.o14_1.g16_1;
  this.o15_1 = json.o14_1.i16_1;
  this.p15_1 = json.o14_1.j16_1;
  this.q15_1 = json.o14_1.l16_1;
  this.r15_1 = json.o14_1.s16_1;
  this.s15_1 = json.o14_1.n16_1;
  this.t15_1 = json.o14_1.o16_1;
  this.u15_1 = json.o14_1.p16_1;
  this.v15_1 = json.o14_1.q16_1;
  this.w15_1 = json.o14_1.r16_1;
  this.x15_1 = json.o14_1.m16_1;
  this.y15_1 = json.o14_1.f16_1;
  this.z15_1 = json.o14_1.k16_1;
  this.a16_1 = json.zo();
}
protoOf(JsonBuilder).b16 = function () {
  if (this.z15_1) {
    // Inline function 'kotlin.require' call
    // Inline function 'kotlin.contracts.contract' call
    if (!(this.q15_1 === 'type')) {
      // Inline function 'kotlinx.serialization.json.JsonBuilder.build.<anonymous>' call
      var message = 'Class discriminator should not be specified when array polymorphism is specified';
      throw IllegalArgumentException_init_$Create$(toString(message));
    }
    // Inline function 'kotlin.require' call
    // Inline function 'kotlin.contracts.contract' call
    if (!this.r15_1.equals(ClassDiscriminatorMode_POLYMORPHIC_getInstance())) {
      // Inline function 'kotlinx.serialization.json.JsonBuilder.build.<anonymous>' call
      var message_0 = 'useArrayPolymorphism option can only be used if classDiscriminatorMode in a default POLYMORPHIC state.';
      throw IllegalArgumentException_init_$Create$(toString(message_0));
    }
  }
  if (!this.n15_1) {
    // Inline function 'kotlin.require' call
    // Inline function 'kotlin.contracts.contract' call
    if (!(this.o15_1 === '    ')) {
      // Inline function 'kotlinx.serialization.json.JsonBuilder.build.<anonymous>' call
      var message_1 = 'Indent should not be specified when default printing mode is used';
      throw IllegalArgumentException_init_$Create$(toString(message_1));
    }
  } else if (!(this.o15_1 === '    ')) {
    var tmp$ret$4;
    $l$block: {
      // Inline function 'kotlin.text.all' call
      var indexedObject = this.o15_1;
      var inductionVariable = 0;
      while (inductionVariable < charSequenceLength(indexedObject)) {
        var element = charSequenceGet(indexedObject, inductionVariable);
        inductionVariable = inductionVariable + 1 | 0;
        // Inline function 'kotlinx.serialization.json.JsonBuilder.build.<anonymous>' call
        if (!(element === _Char___init__impl__6a9atx(32) || element === _Char___init__impl__6a9atx(9) || element === _Char___init__impl__6a9atx(13) || element === _Char___init__impl__6a9atx(10))) {
          tmp$ret$4 = false;
          break $l$block;
        }
      }
      tmp$ret$4 = true;
    }
    var allWhitespaces = tmp$ret$4;
    // Inline function 'kotlin.require' call
    // Inline function 'kotlin.contracts.contract' call
    if (!allWhitespaces) {
      // Inline function 'kotlinx.serialization.json.JsonBuilder.build.<anonymous>' call
      var message_2 = 'Only whitespace, tab, newline and carriage return are allowed as pretty print symbols. Had ' + this.o15_1;
      throw IllegalArgumentException_init_$Create$(toString(message_2));
    }
  }
  return new JsonConfiguration(this.j15_1, this.l15_1, this.m15_1, this.y15_1, this.n15_1, this.k15_1, this.o15_1, this.p15_1, this.z15_1, this.q15_1, this.x15_1, this.s15_1, this.t15_1, this.u15_1, this.v15_1, this.w15_1, this.r15_1);
};
function validateConfiguration($this) {
  if (equals($this.zo(), EmptySerializersModule()))
    return Unit_instance;
  var collector = new PolymorphismValidator($this.o14_1.k16_1, $this.o14_1.l16_1);
  $this.zo().w13(collector);
}
function JsonImpl(configuration, module_0) {
  Json.call(this, configuration, module_0);
  validateConfiguration(this);
}
function JsonClassDiscriminator() {
}
function JsonNames() {
}
function JsonConfiguration(encodeDefaults, ignoreUnknownKeys, isLenient, allowStructuredMapKeys, prettyPrint, explicitNulls, prettyPrintIndent, coerceInputValues, useArrayPolymorphism, classDiscriminator, allowSpecialFloatingPointValues, useAlternativeNames, namingStrategy, decodeEnumsCaseInsensitive, allowTrailingComma, allowComments, classDiscriminatorMode) {
  encodeDefaults = encodeDefaults === VOID ? false : encodeDefaults;
  ignoreUnknownKeys = ignoreUnknownKeys === VOID ? false : ignoreUnknownKeys;
  isLenient = isLenient === VOID ? false : isLenient;
  allowStructuredMapKeys = allowStructuredMapKeys === VOID ? false : allowStructuredMapKeys;
  prettyPrint = prettyPrint === VOID ? false : prettyPrint;
  explicitNulls = explicitNulls === VOID ? true : explicitNulls;
  prettyPrintIndent = prettyPrintIndent === VOID ? '    ' : prettyPrintIndent;
  coerceInputValues = coerceInputValues === VOID ? false : coerceInputValues;
  useArrayPolymorphism = useArrayPolymorphism === VOID ? false : useArrayPolymorphism;
  classDiscriminator = classDiscriminator === VOID ? 'type' : classDiscriminator;
  allowSpecialFloatingPointValues = allowSpecialFloatingPointValues === VOID ? false : allowSpecialFloatingPointValues;
  useAlternativeNames = useAlternativeNames === VOID ? true : useAlternativeNames;
  namingStrategy = namingStrategy === VOID ? null : namingStrategy;
  decodeEnumsCaseInsensitive = decodeEnumsCaseInsensitive === VOID ? false : decodeEnumsCaseInsensitive;
  allowTrailingComma = allowTrailingComma === VOID ? false : allowTrailingComma;
  allowComments = allowComments === VOID ? false : allowComments;
  classDiscriminatorMode = classDiscriminatorMode === VOID ? ClassDiscriminatorMode_POLYMORPHIC_getInstance() : classDiscriminatorMode;
  this.c16_1 = encodeDefaults;
  this.d16_1 = ignoreUnknownKeys;
  this.e16_1 = isLenient;
  this.f16_1 = allowStructuredMapKeys;
  this.g16_1 = prettyPrint;
  this.h16_1 = explicitNulls;
  this.i16_1 = prettyPrintIndent;
  this.j16_1 = coerceInputValues;
  this.k16_1 = useArrayPolymorphism;
  this.l16_1 = classDiscriminator;
  this.m16_1 = allowSpecialFloatingPointValues;
  this.n16_1 = useAlternativeNames;
  this.o16_1 = namingStrategy;
  this.p16_1 = decodeEnumsCaseInsensitive;
  this.q16_1 = allowTrailingComma;
  this.r16_1 = allowComments;
  this.s16_1 = classDiscriminatorMode;
}
protoOf(JsonConfiguration).toString = function () {
  return 'JsonConfiguration(encodeDefaults=' + this.c16_1 + ', ignoreUnknownKeys=' + this.d16_1 + ', isLenient=' + this.e16_1 + ', ' + ('allowStructuredMapKeys=' + this.f16_1 + ', prettyPrint=' + this.g16_1 + ', explicitNulls=' + this.h16_1 + ', ') + ("prettyPrintIndent='" + this.i16_1 + "', coerceInputValues=" + this.j16_1 + ', useArrayPolymorphism=' + this.k16_1 + ', ') + ("classDiscriminator='" + this.l16_1 + "', allowSpecialFloatingPointValues=" + this.m16_1 + ', ') + ('useAlternativeNames=' + this.n16_1 + ', namingStrategy=' + toString_0(this.o16_1) + ', decodeEnumsCaseInsensitive=' + this.p16_1 + ', ') + ('allowTrailingComma=' + this.q16_1 + ', allowComments=' + this.r16_1 + ', classDiscriminatorMode=' + this.s16_1.toString() + ')');
};
var ClassDiscriminatorMode_NONE_instance;
var ClassDiscriminatorMode_ALL_JSON_OBJECTS_instance;
var ClassDiscriminatorMode_POLYMORPHIC_instance;
var ClassDiscriminatorMode_entriesInitialized;
function ClassDiscriminatorMode_initEntries() {
  if (ClassDiscriminatorMode_entriesInitialized)
    return Unit_instance;
  ClassDiscriminatorMode_entriesInitialized = true;
  ClassDiscriminatorMode_NONE_instance = new ClassDiscriminatorMode('NONE', 0);
  ClassDiscriminatorMode_ALL_JSON_OBJECTS_instance = new ClassDiscriminatorMode('ALL_JSON_OBJECTS', 1);
  ClassDiscriminatorMode_POLYMORPHIC_instance = new ClassDiscriminatorMode('POLYMORPHIC', 2);
}
function ClassDiscriminatorMode(name, ordinal) {
  Enum.call(this, name, ordinal);
}
function ClassDiscriminatorMode_NONE_getInstance() {
  ClassDiscriminatorMode_initEntries();
  return ClassDiscriminatorMode_NONE_instance;
}
function ClassDiscriminatorMode_POLYMORPHIC_getInstance() {
  ClassDiscriminatorMode_initEntries();
  return ClassDiscriminatorMode_POLYMORPHIC_instance;
}
function JsonDecoder() {
}
function get_jsonUnquotedLiteralDescriptor() {
  _init_properties_JsonElement_kt__7cbdc2();
  return jsonUnquotedLiteralDescriptor;
}
var jsonUnquotedLiteralDescriptor;
function Companion() {
}
var Companion_instance;
function Companion_getInstance_3() {
  return Companion_instance;
}
function JsonObject$toString$lambda(_destruct__k2r9zo) {
  // Inline function 'kotlin.collections.component1' call
  var k = _destruct__k2r9zo.z1();
  // Inline function 'kotlin.collections.component2' call
  var v = _destruct__k2r9zo.a2();
  // Inline function 'kotlin.text.buildString' call
  // Inline function 'kotlin.contracts.contract' call
  // Inline function 'kotlin.apply' call
  var this_0 = StringBuilder_init_$Create$();
  // Inline function 'kotlin.contracts.contract' call
  // Inline function 'kotlinx.serialization.json.JsonObject.toString.<anonymous>.<anonymous>' call
  printQuoted(this_0, k);
  this_0.d8(_Char___init__impl__6a9atx(58));
  this_0.b8(v);
  return this_0.toString();
}
function JsonObject(content) {
  JsonElement.call(this);
  this.v16_1 = content;
}
protoOf(JsonObject).equals = function (other) {
  return equals(this.v16_1, other);
};
protoOf(JsonObject).hashCode = function () {
  return hashCode(this.v16_1);
};
protoOf(JsonObject).toString = function () {
  var tmp = this.v16_1.g2();
  return joinToString(tmp, ',', '{', '}', VOID, VOID, JsonObject$toString$lambda);
};
protoOf(JsonObject).w16 = function (key) {
  return this.v16_1.b2(key);
};
protoOf(JsonObject).b2 = function (key) {
  if (!(!(key == null) ? typeof key === 'string' : false))
    return false;
  return this.w16((!(key == null) ? typeof key === 'string' : false) ? key : THROW_CCE());
};
protoOf(JsonObject).ic = function (key) {
  return this.v16_1.d2(key);
};
protoOf(JsonObject).d2 = function (key) {
  if (!(!(key == null) ? typeof key === 'string' : false))
    return null;
  return this.ic((!(key == null) ? typeof key === 'string' : false) ? key : THROW_CCE());
};
protoOf(JsonObject).r = function () {
  return this.v16_1.r();
};
protoOf(JsonObject).g2 = function () {
  return this.v16_1.g2();
};
protoOf(JsonObject).e2 = function () {
  return this.v16_1.e2();
};
protoOf(JsonObject).p = function () {
  return this.v16_1.p();
};
protoOf(JsonObject).f2 = function () {
  return this.v16_1.f2();
};
function get_jsonObject(_this__u8e3s4) {
  _init_properties_JsonElement_kt__7cbdc2();
  var tmp0_elvis_lhs = _this__u8e3s4 instanceof JsonObject ? _this__u8e3s4 : null;
  var tmp;
  if (tmp0_elvis_lhs == null) {
    error(_this__u8e3s4, 'JsonObject');
  } else {
    tmp = tmp0_elvis_lhs;
  }
  return tmp;
}
function Companion_0() {
}
var Companion_instance_0;
function Companion_getInstance_4() {
  return Companion_instance_0;
}
function JsonElement() {
}
function Companion_1() {
}
var Companion_instance_1;
function Companion_getInstance_5() {
  return Companion_instance_1;
}
function JsonArray(content) {
  JsonElement.call(this);
  this.x16_1 = content;
}
protoOf(JsonArray).equals = function (other) {
  return equals(this.x16_1, other);
};
protoOf(JsonArray).hashCode = function () {
  return hashCode(this.x16_1);
};
protoOf(JsonArray).toString = function () {
  return joinToString(this.x16_1, ',', '[', ']');
};
protoOf(JsonArray).y16 = function (element) {
  return this.x16_1.u(element);
};
protoOf(JsonArray).u = function (element) {
  if (!(element instanceof JsonElement))
    return false;
  return this.y16(element instanceof JsonElement ? element : THROW_CCE());
};
protoOf(JsonArray).z16 = function (elements) {
  return this.x16_1.x1(elements);
};
protoOf(JsonArray).x1 = function (elements) {
  return this.z16(elements);
};
protoOf(JsonArray).q = function (index) {
  return this.x16_1.q(index);
};
protoOf(JsonArray).a17 = function (element) {
  return this.x16_1.x(element);
};
protoOf(JsonArray).x = function (element) {
  if (!(element instanceof JsonElement))
    return -1;
  return this.a17(element instanceof JsonElement ? element : THROW_CCE());
};
protoOf(JsonArray).r = function () {
  return this.x16_1.r();
};
protoOf(JsonArray).m = function () {
  return this.x16_1.m();
};
protoOf(JsonArray).s = function (index) {
  return this.x16_1.s(index);
};
protoOf(JsonArray).y1 = function (fromIndex, toIndex) {
  return this.x16_1.y1(fromIndex, toIndex);
};
protoOf(JsonArray).p = function () {
  return this.x16_1.p();
};
function Companion_2() {
}
var Companion_instance_2;
function Companion_getInstance_6() {
  return Companion_instance_2;
}
function JsonPrimitive() {
  JsonElement.call(this);
}
protoOf(JsonPrimitive).toString = function () {
  return this.c17();
};
function get_doubleOrNull(_this__u8e3s4) {
  _init_properties_JsonElement_kt__7cbdc2();
  return toDoubleOrNull(_this__u8e3s4.c17());
}
function error(_this__u8e3s4, element) {
  _init_properties_JsonElement_kt__7cbdc2();
  throw IllegalArgumentException_init_$Create$('Element ' + toString(getKClassFromExpression(_this__u8e3s4)) + ' is not a ' + element);
}
function JsonNull() {
  JsonNull_instance = this;
  JsonPrimitive.call(this);
  this.d17_1 = 'null';
}
protoOf(JsonNull).b17 = function () {
  return false;
};
protoOf(JsonNull).c17 = function () {
  return this.d17_1;
};
protoOf(JsonNull).e17 = function () {
  return JsonNullSerializer_getInstance();
};
protoOf(JsonNull).ew = function (typeParamsSerializers) {
  return this.e17();
};
var JsonNull_instance;
function JsonNull_getInstance() {
  if (JsonNull_instance == null)
    new JsonNull();
  return JsonNull_instance;
}
function JsonPrimitive_0(value) {
  _init_properties_JsonElement_kt__7cbdc2();
  if (value == null)
    return JsonNull_getInstance();
  return new JsonLiteral(value, true);
}
function JsonLiteral(body, isString, coerceToInlineType) {
  coerceToInlineType = coerceToInlineType === VOID ? null : coerceToInlineType;
  JsonPrimitive.call(this);
  this.f17_1 = isString;
  this.g17_1 = coerceToInlineType;
  this.h17_1 = toString(body);
  if (!(this.g17_1 == null)) {
    // Inline function 'kotlin.require' call
    // Inline function 'kotlin.contracts.contract' call
    // Inline function 'kotlin.require' call
    // Inline function 'kotlin.contracts.contract' call
    if (!this.g17_1.tm()) {
      // Inline function 'kotlin.require.<anonymous>' call
      var message = 'Failed requirement.';
      throw IllegalArgumentException_init_$Create$(toString(message));
    }
  }
}
protoOf(JsonLiteral).b17 = function () {
  return this.f17_1;
};
protoOf(JsonLiteral).c17 = function () {
  return this.h17_1;
};
protoOf(JsonLiteral).toString = function () {
  var tmp;
  if (this.f17_1) {
    // Inline function 'kotlin.text.buildString' call
    // Inline function 'kotlin.contracts.contract' call
    // Inline function 'kotlin.apply' call
    var this_0 = StringBuilder_init_$Create$();
    // Inline function 'kotlin.contracts.contract' call
    // Inline function 'kotlinx.serialization.json.JsonLiteral.toString.<anonymous>' call
    printQuoted(this_0, this.h17_1);
    tmp = this_0.toString();
  } else {
    tmp = this.h17_1;
  }
  return tmp;
};
protoOf(JsonLiteral).equals = function (other) {
  if (this === other)
    return true;
  if (other == null || !getKClassFromExpression(this).equals(getKClassFromExpression(other)))
    return false;
  if (!(other instanceof JsonLiteral))
    THROW_CCE();
  if (!(this.f17_1 === other.f17_1))
    return false;
  if (!(this.h17_1 === other.h17_1))
    return false;
  return true;
};
protoOf(JsonLiteral).hashCode = function () {
  var result = getBooleanHashCode(this.f17_1);
  result = imul(31, result) + getStringHashCode(this.h17_1) | 0;
  return result;
};
function get_booleanOrNull(_this__u8e3s4) {
  _init_properties_JsonElement_kt__7cbdc2();
  return toBooleanStrictOrNull_0(_this__u8e3s4.c17());
}
function get_int(_this__u8e3s4) {
  _init_properties_JsonElement_kt__7cbdc2();
  // Inline function 'kotlinx.serialization.json.mapExceptions' call
  var tmp;
  try {
    // Inline function 'kotlinx.serialization.json.<get-int>.<anonymous>' call
    tmp = (new StringJsonLexer(_this__u8e3s4.c17())).i17();
  } catch ($p) {
    var tmp_0;
    if ($p instanceof JsonDecodingException) {
      var e = $p;
      throw NumberFormatException_init_$Create$(e.message);
    } else {
      throw $p;
    }
  }
  var result = tmp;
  // Inline function 'kotlin.ranges.contains' call
  var this_0 = numberRangeToNumber(-2147483648, 2147483647);
  if (!contains(isInterface(this_0, ClosedRange) ? this_0 : THROW_CCE(), result))
    throw NumberFormatException_init_$Create$(_this__u8e3s4.c17() + ' is not an Int');
  return result.g1();
}
function get_long(_this__u8e3s4) {
  _init_properties_JsonElement_kt__7cbdc2();
  // Inline function 'kotlinx.serialization.json.mapExceptions' call
  var tmp;
  try {
    // Inline function 'kotlinx.serialization.json.<get-long>.<anonymous>' call
    tmp = (new StringJsonLexer(_this__u8e3s4.c17())).i17();
  } catch ($p) {
    var tmp_0;
    if ($p instanceof JsonDecodingException) {
      var e = $p;
      throw NumberFormatException_init_$Create$(e.message);
    } else {
      throw $p;
    }
  }
  return tmp;
}
function get_float(_this__u8e3s4) {
  _init_properties_JsonElement_kt__7cbdc2();
  // Inline function 'kotlin.text.toFloat' call
  var this_0 = _this__u8e3s4.c17();
  // Inline function 'kotlin.js.unsafeCast' call
  // Inline function 'kotlin.js.asDynamic' call
  return toDouble(this_0);
}
function get_double(_this__u8e3s4) {
  _init_properties_JsonElement_kt__7cbdc2();
  return toDouble(_this__u8e3s4.c17());
}
function get_contentOrNull(_this__u8e3s4) {
  _init_properties_JsonElement_kt__7cbdc2();
  var tmp;
  if (_this__u8e3s4 instanceof JsonNull) {
    tmp = null;
  } else {
    tmp = _this__u8e3s4.c17();
  }
  return tmp;
}
function get_jsonPrimitive(_this__u8e3s4) {
  _init_properties_JsonElement_kt__7cbdc2();
  var tmp0_elvis_lhs = _this__u8e3s4 instanceof JsonPrimitive ? _this__u8e3s4 : null;
  var tmp;
  if (tmp0_elvis_lhs == null) {
    error(_this__u8e3s4, 'JsonPrimitive');
  } else {
    tmp = tmp0_elvis_lhs;
  }
  return tmp;
}
var properties_initialized_JsonElement_kt_abxy8s;
function _init_properties_JsonElement_kt__7cbdc2() {
  if (!properties_initialized_JsonElement_kt_abxy8s) {
    properties_initialized_JsonElement_kt_abxy8s = true;
    jsonUnquotedLiteralDescriptor = InlinePrimitiveDescriptor('kotlinx.serialization.json.JsonUnquotedLiteral', serializer(StringCompanionObject_instance));
  }
}
function JsonElementSerializer$descriptor$lambda($this$buildSerialDescriptor) {
  $this$buildSerialDescriptor.yl('JsonPrimitive', defer(JsonElementSerializer$descriptor$lambda$lambda));
  $this$buildSerialDescriptor.yl('JsonNull', defer(JsonElementSerializer$descriptor$lambda$lambda_0));
  $this$buildSerialDescriptor.yl('JsonLiteral', defer(JsonElementSerializer$descriptor$lambda$lambda_1));
  $this$buildSerialDescriptor.yl('JsonObject', defer(JsonElementSerializer$descriptor$lambda$lambda_2));
  $this$buildSerialDescriptor.yl('JsonArray', defer(JsonElementSerializer$descriptor$lambda$lambda_3));
  return Unit_instance;
}
function JsonElementSerializer$descriptor$lambda$lambda() {
  return JsonPrimitiveSerializer_getInstance().j17_1;
}
function JsonElementSerializer$descriptor$lambda$lambda_0() {
  return JsonNullSerializer_getInstance().k17_1;
}
function JsonElementSerializer$descriptor$lambda$lambda_1() {
  return JsonLiteralSerializer_getInstance().l17_1;
}
function JsonElementSerializer$descriptor$lambda$lambda_2() {
  return JsonObjectSerializer_getInstance().m17_1;
}
function JsonElementSerializer$descriptor$lambda$lambda_3() {
  return JsonArraySerializer_getInstance().n17_1;
}
function JsonElementSerializer() {
  JsonElementSerializer_instance = this;
  var tmp = this;
  var tmp_0 = SEALED_getInstance();
  tmp.o17_1 = buildSerialDescriptor('kotlinx.serialization.json.JsonElement', tmp_0, [], JsonElementSerializer$descriptor$lambda);
}
protoOf(JsonElementSerializer).nl = function () {
  return this.o17_1;
};
protoOf(JsonElementSerializer).p17 = function (encoder, value) {
  verify(encoder);
  if (value instanceof JsonPrimitive) {
    encoder.bq(JsonPrimitiveSerializer_getInstance(), value);
  } else {
    if (value instanceof JsonObject) {
      encoder.bq(JsonObjectSerializer_getInstance(), value);
    } else {
      if (value instanceof JsonArray) {
        encoder.bq(JsonArraySerializer_getInstance(), value);
      } else {
        noWhenBranchMatchedException();
      }
    }
  }
};
protoOf(JsonElementSerializer).ol = function (encoder, value) {
  return this.p17(encoder, value instanceof JsonElement ? value : THROW_CCE());
};
protoOf(JsonElementSerializer).pl = function (decoder) {
  var input = asJsonDecoder(decoder);
  return input.u16();
};
var JsonElementSerializer_instance;
function JsonElementSerializer_getInstance() {
  if (JsonElementSerializer_instance == null)
    new JsonElementSerializer();
  return JsonElementSerializer_instance;
}
function JsonObjectDescriptor() {
  JsonObjectDescriptor_instance = this;
  this.q17_1 = MapSerializer(serializer(StringCompanionObject_instance), JsonElementSerializer_getInstance()).nl();
  this.r17_1 = 'kotlinx.serialization.json.JsonObject';
}
protoOf(JsonObjectDescriptor).rm = function () {
  return this.r17_1;
};
protoOf(JsonObjectDescriptor).wm = function (index) {
  return this.q17_1.wm(index);
};
protoOf(JsonObjectDescriptor).xm = function (name) {
  return this.q17_1.xm(name);
};
protoOf(JsonObjectDescriptor).ym = function (index) {
  return this.q17_1.ym(index);
};
protoOf(JsonObjectDescriptor).zm = function (index) {
  return this.q17_1.zm(index);
};
protoOf(JsonObjectDescriptor).an = function (index) {
  return this.q17_1.an(index);
};
protoOf(JsonObjectDescriptor).sm = function () {
  return this.q17_1.sm();
};
protoOf(JsonObjectDescriptor).nm = function () {
  return this.q17_1.nm();
};
protoOf(JsonObjectDescriptor).tm = function () {
  return this.q17_1.tm();
};
protoOf(JsonObjectDescriptor).um = function () {
  return this.q17_1.um();
};
protoOf(JsonObjectDescriptor).vm = function () {
  return this.q17_1.vm();
};
var JsonObjectDescriptor_instance;
function JsonObjectDescriptor_getInstance() {
  if (JsonObjectDescriptor_instance == null)
    new JsonObjectDescriptor();
  return JsonObjectDescriptor_instance;
}
function JsonObjectSerializer() {
  JsonObjectSerializer_instance = this;
  this.m17_1 = JsonObjectDescriptor_getInstance();
}
protoOf(JsonObjectSerializer).nl = function () {
  return this.m17_1;
};
protoOf(JsonObjectSerializer).s17 = function (encoder, value) {
  verify(encoder);
  MapSerializer(serializer(StringCompanionObject_instance), JsonElementSerializer_getInstance()).ol(encoder, value);
};
protoOf(JsonObjectSerializer).ol = function (encoder, value) {
  return this.s17(encoder, value instanceof JsonObject ? value : THROW_CCE());
};
protoOf(JsonObjectSerializer).pl = function (decoder) {
  verify_0(decoder);
  return new JsonObject(MapSerializer(serializer(StringCompanionObject_instance), JsonElementSerializer_getInstance()).pl(decoder));
};
var JsonObjectSerializer_instance;
function JsonObjectSerializer_getInstance() {
  if (JsonObjectSerializer_instance == null)
    new JsonObjectSerializer();
  return JsonObjectSerializer_instance;
}
function JsonArrayDescriptor() {
  JsonArrayDescriptor_instance = this;
  this.t17_1 = ListSerializer(JsonElementSerializer_getInstance()).nl();
  this.u17_1 = 'kotlinx.serialization.json.JsonArray';
}
protoOf(JsonArrayDescriptor).rm = function () {
  return this.u17_1;
};
protoOf(JsonArrayDescriptor).wm = function (index) {
  return this.t17_1.wm(index);
};
protoOf(JsonArrayDescriptor).xm = function (name) {
  return this.t17_1.xm(name);
};
protoOf(JsonArrayDescriptor).ym = function (index) {
  return this.t17_1.ym(index);
};
protoOf(JsonArrayDescriptor).zm = function (index) {
  return this.t17_1.zm(index);
};
protoOf(JsonArrayDescriptor).an = function (index) {
  return this.t17_1.an(index);
};
protoOf(JsonArrayDescriptor).sm = function () {
  return this.t17_1.sm();
};
protoOf(JsonArrayDescriptor).nm = function () {
  return this.t17_1.nm();
};
protoOf(JsonArrayDescriptor).tm = function () {
  return this.t17_1.tm();
};
protoOf(JsonArrayDescriptor).um = function () {
  return this.t17_1.um();
};
protoOf(JsonArrayDescriptor).vm = function () {
  return this.t17_1.vm();
};
var JsonArrayDescriptor_instance;
function JsonArrayDescriptor_getInstance() {
  if (JsonArrayDescriptor_instance == null)
    new JsonArrayDescriptor();
  return JsonArrayDescriptor_instance;
}
function JsonArraySerializer() {
  JsonArraySerializer_instance = this;
  this.n17_1 = JsonArrayDescriptor_getInstance();
}
protoOf(JsonArraySerializer).nl = function () {
  return this.n17_1;
};
protoOf(JsonArraySerializer).v17 = function (encoder, value) {
  verify(encoder);
  ListSerializer(JsonElementSerializer_getInstance()).ol(encoder, value);
};
protoOf(JsonArraySerializer).ol = function (encoder, value) {
  return this.v17(encoder, value instanceof JsonArray ? value : THROW_CCE());
};
protoOf(JsonArraySerializer).pl = function (decoder) {
  verify_0(decoder);
  return new JsonArray(ListSerializer(JsonElementSerializer_getInstance()).pl(decoder));
};
var JsonArraySerializer_instance;
function JsonArraySerializer_getInstance() {
  if (JsonArraySerializer_instance == null)
    new JsonArraySerializer();
  return JsonArraySerializer_instance;
}
function JsonPrimitiveSerializer() {
  JsonPrimitiveSerializer_instance = this;
  this.j17_1 = buildSerialDescriptor('kotlinx.serialization.json.JsonPrimitive', STRING_getInstance(), []);
}
protoOf(JsonPrimitiveSerializer).nl = function () {
  return this.j17_1;
};
protoOf(JsonPrimitiveSerializer).w17 = function (encoder, value) {
  verify(encoder);
  var tmp;
  if (value instanceof JsonNull) {
    encoder.bq(JsonNullSerializer_getInstance(), JsonNull_getInstance());
    tmp = Unit_instance;
  } else {
    var tmp_0 = JsonLiteralSerializer_getInstance();
    encoder.bq(tmp_0, value instanceof JsonLiteral ? value : THROW_CCE());
    tmp = Unit_instance;
  }
  return tmp;
};
protoOf(JsonPrimitiveSerializer).ol = function (encoder, value) {
  return this.w17(encoder, value instanceof JsonPrimitive ? value : THROW_CCE());
};
protoOf(JsonPrimitiveSerializer).pl = function (decoder) {
  var result = asJsonDecoder(decoder).u16();
  if (!(result instanceof JsonPrimitive))
    throw JsonDecodingException_0(-1, 'Unexpected JSON element, expected JsonPrimitive, had ' + toString(getKClassFromExpression(result)), toString(result));
  return result;
};
var JsonPrimitiveSerializer_instance;
function JsonPrimitiveSerializer_getInstance() {
  if (JsonPrimitiveSerializer_instance == null)
    new JsonPrimitiveSerializer();
  return JsonPrimitiveSerializer_instance;
}
function defer(deferred) {
  return new defer$1(deferred);
}
function JsonNullSerializer() {
  JsonNullSerializer_instance = this;
  this.k17_1 = buildSerialDescriptor('kotlinx.serialization.json.JsonNull', ENUM_getInstance(), []);
}
protoOf(JsonNullSerializer).nl = function () {
  return this.k17_1;
};
protoOf(JsonNullSerializer).x17 = function (encoder, value) {
  verify(encoder);
  encoder.fp();
};
protoOf(JsonNullSerializer).ol = function (encoder, value) {
  return this.x17(encoder, value instanceof JsonNull ? value : THROW_CCE());
};
protoOf(JsonNullSerializer).pl = function (decoder) {
  verify_0(decoder);
  if (decoder.wn()) {
    throw new JsonDecodingException("Expected 'null' literal");
  }
  decoder.xn();
  return JsonNull_getInstance();
};
var JsonNullSerializer_instance;
function JsonNullSerializer_getInstance() {
  if (JsonNullSerializer_instance == null)
    new JsonNullSerializer();
  return JsonNullSerializer_instance;
}
function JsonLiteralSerializer() {
  JsonLiteralSerializer_instance = this;
  this.l17_1 = PrimitiveSerialDescriptor('kotlinx.serialization.json.JsonLiteral', STRING_getInstance());
}
protoOf(JsonLiteralSerializer).nl = function () {
  return this.l17_1;
};
protoOf(JsonLiteralSerializer).y17 = function (encoder, value) {
  verify(encoder);
  if (value.f17_1) {
    return encoder.op(value.h17_1);
  }
  if (!(value.g17_1 == null)) {
    return encoder.pp(value.g17_1).op(value.h17_1);
  }
  var tmp0_safe_receiver = toLongOrNull(value.h17_1);
  if (tmp0_safe_receiver == null)
    null;
  else {
    // Inline function 'kotlin.let' call
    // Inline function 'kotlin.contracts.contract' call
    return encoder.kp(tmp0_safe_receiver);
  }
  var tmp1_safe_receiver = toULongOrNull(value.h17_1);
  var tmp = tmp1_safe_receiver;
  if ((tmp == null ? null : new ULong(tmp)) == null)
    null;
  else {
    // Inline function 'kotlin.let' call
    var tmp_0 = tmp1_safe_receiver;
    // Inline function 'kotlin.contracts.contract' call
    var it = (tmp_0 == null ? null : new ULong(tmp_0)).tk_1;
    var tmp_1 = encoder.pp(serializer_0(Companion_getInstance()).nl());
    // Inline function 'kotlin.ULong.toLong' call
    var tmp$ret$1 = _ULong___get_data__impl__fggpzb(it);
    tmp_1.kp(tmp$ret$1);
    return Unit_instance;
  }
  var tmp2_safe_receiver = toDoubleOrNull(value.h17_1);
  if (tmp2_safe_receiver == null)
    null;
  else {
    // Inline function 'kotlin.let' call
    // Inline function 'kotlin.contracts.contract' call
    return encoder.mp(tmp2_safe_receiver);
  }
  var tmp3_safe_receiver = toBooleanStrictOrNull(value.h17_1);
  if (tmp3_safe_receiver == null)
    null;
  else {
    // Inline function 'kotlin.let' call
    // Inline function 'kotlin.contracts.contract' call
    return encoder.gp(tmp3_safe_receiver);
  }
  encoder.op(value.h17_1);
};
protoOf(JsonLiteralSerializer).ol = function (encoder, value) {
  return this.y17(encoder, value instanceof JsonLiteral ? value : THROW_CCE());
};
protoOf(JsonLiteralSerializer).pl = function (decoder) {
  var result = asJsonDecoder(decoder).u16();
  if (!(result instanceof JsonLiteral))
    throw JsonDecodingException_0(-1, 'Unexpected JSON element, expected JsonLiteral, had ' + toString(getKClassFromExpression(result)), toString(result));
  return result;
};
var JsonLiteralSerializer_instance;
function JsonLiteralSerializer_getInstance() {
  if (JsonLiteralSerializer_instance == null)
    new JsonLiteralSerializer();
  return JsonLiteralSerializer_instance;
}
function verify(encoder) {
  asJsonEncoder(encoder);
}
function asJsonDecoder(_this__u8e3s4) {
  var tmp0_elvis_lhs = isInterface(_this__u8e3s4, JsonDecoder) ? _this__u8e3s4 : null;
  var tmp;
  if (tmp0_elvis_lhs == null) {
    throw IllegalStateException_init_$Create$('This serializer can be used only with Json format.' + ('Expected Decoder to be JsonDecoder, got ' + toString(getKClassFromExpression(_this__u8e3s4))));
  } else {
    tmp = tmp0_elvis_lhs;
  }
  return tmp;
}
function verify_0(decoder) {
  asJsonDecoder(decoder);
}
function asJsonEncoder(_this__u8e3s4) {
  var tmp0_elvis_lhs = isInterface(_this__u8e3s4, JsonEncoder) ? _this__u8e3s4 : null;
  var tmp;
  if (tmp0_elvis_lhs == null) {
    throw IllegalStateException_init_$Create$('This serializer can be used only with Json format.' + ('Expected Encoder to be JsonEncoder, got ' + toString(getKClassFromExpression(_this__u8e3s4))));
  } else {
    tmp = tmp0_elvis_lhs;
  }
  return tmp;
}
function _get_original__l7ku1m($this) {
  // Inline function 'kotlin.getValue' call
  var this_0 = $this.z17_1;
  original$factory();
  return this_0.a2();
}
function defer$1($deferred) {
  this.z17_1 = lazy($deferred);
}
protoOf(defer$1).rm = function () {
  return _get_original__l7ku1m(this).rm();
};
protoOf(defer$1).sm = function () {
  return _get_original__l7ku1m(this).sm();
};
protoOf(defer$1).um = function () {
  return _get_original__l7ku1m(this).um();
};
protoOf(defer$1).wm = function (index) {
  return _get_original__l7ku1m(this).wm(index);
};
protoOf(defer$1).xm = function (name) {
  return _get_original__l7ku1m(this).xm(name);
};
protoOf(defer$1).ym = function (index) {
  return _get_original__l7ku1m(this).ym(index);
};
protoOf(defer$1).zm = function (index) {
  return _get_original__l7ku1m(this).zm(index);
};
protoOf(defer$1).an = function (index) {
  return _get_original__l7ku1m(this).an(index);
};
function original$factory() {
  return getPropertyCallableRef('original', 1, KProperty1, function (receiver) {
    return _get_original__l7ku1m(receiver);
  }, null);
}
function JsonEncoder() {
}
function Composer(writer) {
  this.a18_1 = writer;
  this.b18_1 = true;
}
protoOf(Composer).c18 = function () {
  this.b18_1 = true;
};
protoOf(Composer).d18 = function () {
  return Unit_instance;
};
protoOf(Composer).e18 = function () {
  this.b18_1 = false;
};
protoOf(Composer).f18 = function () {
  this.b18_1 = false;
};
protoOf(Composer).g18 = function () {
  return Unit_instance;
};
protoOf(Composer).h18 = function (v) {
  return this.a18_1.i18(v);
};
protoOf(Composer).j18 = function (v) {
  return this.a18_1.k18(v);
};
protoOf(Composer).l18 = function (v) {
  return this.a18_1.k18(v.toString());
};
protoOf(Composer).m18 = function (v) {
  return this.a18_1.k18(v.toString());
};
protoOf(Composer).n18 = function (v) {
  return this.a18_1.o18(toLong(v));
};
protoOf(Composer).p18 = function (v) {
  return this.a18_1.o18(toLong(v));
};
protoOf(Composer).q18 = function (v) {
  return this.a18_1.o18(toLong(v));
};
protoOf(Composer).r18 = function (v) {
  return this.a18_1.o18(v);
};
protoOf(Composer).s18 = function (v) {
  return this.a18_1.k18(v.toString());
};
protoOf(Composer).t18 = function (value) {
  return this.a18_1.u18(value);
};
function Composer_0(sb, json) {
  return json.o14_1.g16_1 ? new ComposerWithPrettyPrint(sb, json) : new Composer(sb);
}
function ComposerForUnsignedNumbers(writer, forceQuoting) {
  Composer.call(this, writer);
  this.x18_1 = forceQuoting;
}
protoOf(ComposerForUnsignedNumbers).q18 = function (v) {
  if (this.x18_1) {
    // Inline function 'kotlin.toUInt' call
    var tmp$ret$0 = _UInt___init__impl__l7qpdl(v);
    this.t18(UInt__toString_impl_dbgl21(tmp$ret$0));
  } else {
    // Inline function 'kotlin.toUInt' call
    var tmp$ret$1 = _UInt___init__impl__l7qpdl(v);
    this.j18(UInt__toString_impl_dbgl21(tmp$ret$1));
  }
};
protoOf(ComposerForUnsignedNumbers).r18 = function (v) {
  if (this.x18_1) {
    // Inline function 'kotlin.toULong' call
    var tmp$ret$0 = _ULong___init__impl__c78o9k(v);
    this.t18(ULong__toString_impl_f9au7k(tmp$ret$0));
  } else {
    // Inline function 'kotlin.toULong' call
    var tmp$ret$1 = _ULong___init__impl__c78o9k(v);
    this.j18(ULong__toString_impl_f9au7k(tmp$ret$1));
  }
};
protoOf(ComposerForUnsignedNumbers).n18 = function (v) {
  if (this.x18_1) {
    // Inline function 'kotlin.toUByte' call
    var tmp$ret$0 = _UByte___init__impl__g9hnc4(v);
    this.t18(UByte__toString_impl_v72jg(tmp$ret$0));
  } else {
    // Inline function 'kotlin.toUByte' call
    var tmp$ret$1 = _UByte___init__impl__g9hnc4(v);
    this.j18(UByte__toString_impl_v72jg(tmp$ret$1));
  }
};
protoOf(ComposerForUnsignedNumbers).p18 = function (v) {
  if (this.x18_1) {
    // Inline function 'kotlin.toUShort' call
    var tmp$ret$0 = _UShort___init__impl__jigrne(v);
    this.t18(UShort__toString_impl_edaoee(tmp$ret$0));
  } else {
    // Inline function 'kotlin.toUShort' call
    var tmp$ret$1 = _UShort___init__impl__jigrne(v);
    this.j18(UShort__toString_impl_edaoee(tmp$ret$1));
  }
};
function ComposerForUnquotedLiterals(writer, forceQuoting) {
  Composer.call(this, writer);
  this.a19_1 = forceQuoting;
}
protoOf(ComposerForUnquotedLiterals).t18 = function (value) {
  if (this.a19_1) {
    protoOf(Composer).t18.call(this, value);
  } else {
    protoOf(Composer).j18.call(this, value);
  }
};
function ComposerWithPrettyPrint(writer, json) {
  Composer.call(this, writer);
  this.d19_1 = json;
  this.e19_1 = 0;
}
protoOf(ComposerWithPrettyPrint).c18 = function () {
  this.b18_1 = true;
  this.e19_1 = this.e19_1 + 1 | 0;
};
protoOf(ComposerWithPrettyPrint).d18 = function () {
  this.e19_1 = this.e19_1 - 1 | 0;
};
protoOf(ComposerWithPrettyPrint).e18 = function () {
  this.b18_1 = false;
  this.j18('\n');
  // Inline function 'kotlin.repeat' call
  var times = this.e19_1;
  // Inline function 'kotlin.contracts.contract' call
  var inductionVariable = 0;
  if (inductionVariable < times)
    do {
      var index = inductionVariable;
      inductionVariable = inductionVariable + 1 | 0;
      // Inline function 'kotlinx.serialization.json.internal.ComposerWithPrettyPrint.nextItem.<anonymous>' call
      this.j18(this.d19_1.o14_1.i16_1);
    }
     while (inductionVariable < times);
};
protoOf(ComposerWithPrettyPrint).f18 = function () {
  if (this.b18_1)
    this.b18_1 = false;
  else {
    this.e18();
  }
};
protoOf(ComposerWithPrettyPrint).g18 = function () {
  this.h18(_Char___init__impl__6a9atx(32));
};
function readIfAbsent($this, descriptor, index) {
  $this.g19_1 = (!descriptor.an(index) && descriptor.zm(index).nm());
  return $this.g19_1;
}
function JsonElementMarker$readIfAbsent$ref($boundThis) {
  var l = function (p0, p1) {
    return readIfAbsent($boundThis, p0, p1);
  };
  l.callableName = 'readIfAbsent';
  return l;
}
function JsonElementMarker(descriptor) {
  var tmp = this;
  tmp.f19_1 = new ElementMarker(descriptor, JsonElementMarker$readIfAbsent$ref(this));
  this.g19_1 = false;
}
protoOf(JsonElementMarker).h19 = function (index) {
  this.f19_1.pu(index);
};
protoOf(JsonElementMarker).i19 = function () {
  return this.f19_1.qu();
};
function invalidTrailingComma(_this__u8e3s4, entity) {
  entity = entity === VOID ? 'object' : entity;
  _this__u8e3s4.j19('Trailing comma before the end of JSON ' + entity, _this__u8e3s4.e15_1 - 1 | 0, "Trailing commas are non-complaint JSON and not allowed by default. Use 'allowTrailingCommas = true' in 'Json {}' builder to support them.");
}
function throwInvalidFloatingPointDecoded(_this__u8e3s4, result) {
  _this__u8e3s4.k19('Unexpected special floating-point value ' + toString(result) + '. By default, ' + 'non-finite floating point values are prohibited because they do not conform JSON specification', VOID, "It is possible to deserialize them using 'JsonBuilder.allowSpecialFloatingPointValues = true'");
}
function JsonEncodingException(message) {
  JsonException.call(this, message);
  captureStack(this, JsonEncodingException);
}
function InvalidKeyKindException(keyDescriptor) {
  return new JsonEncodingException("Value of type '" + keyDescriptor.rm() + "' can't be used in JSON as a key in the map. " + ("It should have either primitive or enum kind, but its kind is '" + keyDescriptor.sm().toString() + "'.\n") + "Use 'allowStructuredMapKeys = true' in 'Json {}' builder to convert such maps to [key1, value1, key2, value2,...] arrays.");
}
function JsonDecodingException(message) {
  JsonException.call(this, message);
  captureStack(this, JsonDecodingException);
}
function JsonDecodingException_0(offset, message, input) {
  return JsonDecodingException_1(offset, message + '\nJSON input: ' + toString(minify(input, offset)));
}
function InvalidFloatingPointDecoded(value, key, output) {
  return JsonDecodingException_1(-1, unexpectedFpErrorMessage(value, key, output));
}
function UnknownKeyException(key, input) {
  return JsonDecodingException_1(-1, "Encountered an unknown key '" + key + "'.\n" + "Use 'ignoreUnknownKeys = true' in 'Json {}' builder to ignore unknown keys.\n" + ('Current input: ' + toString(minify(input))));
}
function InvalidFloatingPointEncoded(value, output) {
  return new JsonEncodingException('Unexpected special floating-point value ' + toString(value) + '. By default, ' + 'non-finite floating point values are prohibited because they do not conform JSON specification. ' + "It is possible to deserialize them using 'JsonBuilder.allowSpecialFloatingPointValues = true'\n" + ('Current output: ' + toString(minify(output))));
}
function JsonException(message) {
  SerializationException_init_$Init$(message, this);
  captureStack(this, JsonException);
}
function unexpectedFpErrorMessage(value, key, output) {
  return 'Unexpected special floating-point value ' + toString(value) + ' with key ' + key + '. By default, ' + 'non-finite floating point values are prohibited because they do not conform JSON specification. ' + "It is possible to deserialize them using 'JsonBuilder.allowSpecialFloatingPointValues = true'\n" + ('Current output: ' + toString(minify(output)));
}
function JsonDecodingException_1(offset, message) {
  return new JsonDecodingException(offset >= 0 ? 'Unexpected JSON token at offset ' + offset + ': ' + message : message);
}
function minify(_this__u8e3s4, offset) {
  offset = offset === VOID ? -1 : offset;
  if (charSequenceLength(_this__u8e3s4) < 200)
    return _this__u8e3s4;
  if (offset === -1) {
    var start = charSequenceLength(_this__u8e3s4) - 60 | 0;
    if (start <= 0)
      return _this__u8e3s4;
    // Inline function 'kotlin.text.substring' call
    var endIndex = charSequenceLength(_this__u8e3s4);
    return '.....' + toString(charSequenceSubSequence(_this__u8e3s4, start, endIndex));
  }
  var start_0 = offset - 30 | 0;
  var end = offset + 30 | 0;
  var prefix = start_0 <= 0 ? '' : '.....';
  var suffix = end >= charSequenceLength(_this__u8e3s4) ? '' : '.....';
  // Inline function 'kotlin.text.substring' call
  var startIndex = coerceAtLeast(start_0, 0);
  var endIndex_0 = coerceAtMost(end, charSequenceLength(_this__u8e3s4));
  return prefix + toString(charSequenceSubSequence(_this__u8e3s4, startIndex, endIndex_0)) + suffix;
}
function get_JsonDeserializationNamesKey() {
  _init_properties_JsonNamesMap_kt__cbbp0k();
  return JsonDeserializationNamesKey;
}
var JsonDeserializationNamesKey;
function get_JsonSerializationNamesKey() {
  _init_properties_JsonNamesMap_kt__cbbp0k();
  return JsonSerializationNamesKey;
}
var JsonSerializationNamesKey;
function getJsonNameIndex(_this__u8e3s4, json, name) {
  _init_properties_JsonNamesMap_kt__cbbp0k();
  if (decodeCaseInsensitive(json, _this__u8e3s4)) {
    // Inline function 'kotlin.text.lowercase' call
    // Inline function 'kotlin.js.asDynamic' call
    var tmp$ret$1 = name.toLowerCase();
    return getJsonNameIndexSlowPath(_this__u8e3s4, json, tmp$ret$1);
  }
  var strategy = namingStrategy(_this__u8e3s4, json);
  if (!(strategy == null))
    return getJsonNameIndexSlowPath(_this__u8e3s4, json, name);
  var index = _this__u8e3s4.xm(name);
  if (!(index === -3))
    return index;
  if (!json.o14_1.n16_1)
    return index;
  return getJsonNameIndexSlowPath(_this__u8e3s4, json, name);
}
function getJsonElementName(_this__u8e3s4, json, index) {
  _init_properties_JsonNamesMap_kt__cbbp0k();
  var strategy = namingStrategy(_this__u8e3s4, json);
  return strategy == null ? _this__u8e3s4.wm(index) : serializationNamesIndices(_this__u8e3s4, json, strategy)[index];
}
function namingStrategy(_this__u8e3s4, json) {
  _init_properties_JsonNamesMap_kt__cbbp0k();
  return equals(_this__u8e3s4.sm(), CLASS_getInstance()) ? json.o14_1.o16_1 : null;
}
function deserializationNamesMap(_this__u8e3s4, descriptor) {
  _init_properties_JsonNamesMap_kt__cbbp0k();
  var tmp = get_schemaCache(_this__u8e3s4);
  var tmp_0 = get_JsonDeserializationNamesKey();
  return tmp.m19(descriptor, tmp_0, deserializationNamesMap$lambda(descriptor, _this__u8e3s4));
}
function decodeCaseInsensitive(_this__u8e3s4, descriptor) {
  _init_properties_JsonNamesMap_kt__cbbp0k();
  return _this__u8e3s4.o14_1.p16_1 && equals(descriptor.sm(), ENUM_getInstance());
}
function getJsonNameIndexSlowPath(_this__u8e3s4, json, name) {
  _init_properties_JsonNamesMap_kt__cbbp0k();
  var tmp0_elvis_lhs = deserializationNamesMap(json, _this__u8e3s4).d2(name);
  return tmp0_elvis_lhs == null ? -3 : tmp0_elvis_lhs;
}
function serializationNamesIndices(_this__u8e3s4, json, strategy) {
  _init_properties_JsonNamesMap_kt__cbbp0k();
  var tmp = get_schemaCache(json);
  var tmp_0 = get_JsonSerializationNamesKey();
  return tmp.m19(_this__u8e3s4, tmp_0, serializationNamesIndices$lambda(_this__u8e3s4, strategy));
}
function buildDeserializationNamesMap(_this__u8e3s4, json) {
  _init_properties_JsonNamesMap_kt__cbbp0k();
  // Inline function 'kotlin.collections.mutableMapOf' call
  var builder = LinkedHashMap_init_$Create$();
  var useLowercaseEnums = decodeCaseInsensitive(json, _this__u8e3s4);
  var strategyForClasses = namingStrategy(_this__u8e3s4, json);
  var inductionVariable = 0;
  var last = _this__u8e3s4.um();
  if (inductionVariable < last)
    do {
      var i = inductionVariable;
      inductionVariable = inductionVariable + 1 | 0;
      // Inline function 'kotlin.collections.filterIsInstance' call
      // Inline function 'kotlin.collections.filterIsInstanceTo' call
      var this_0 = _this__u8e3s4.ym(i);
      var destination = ArrayList_init_$Create$();
      var tmp0_iterator = this_0.m();
      while (tmp0_iterator.n()) {
        var element = tmp0_iterator.o();
        if (element instanceof JsonNames) {
          destination.h(element);
        }
      }
      var tmp0_safe_receiver = singleOrNull(destination);
      var tmp1_safe_receiver = tmp0_safe_receiver == null ? null : tmp0_safe_receiver.n19_1;
      if (tmp1_safe_receiver == null)
        null;
      else {
        // Inline function 'kotlin.collections.forEach' call
        var inductionVariable_0 = 0;
        var last_0 = tmp1_safe_receiver.length;
        while (inductionVariable_0 < last_0) {
          var element_0 = tmp1_safe_receiver[inductionVariable_0];
          inductionVariable_0 = inductionVariable_0 + 1 | 0;
          // Inline function 'kotlinx.serialization.json.internal.buildDeserializationNamesMap.<anonymous>' call
          var tmp;
          if (useLowercaseEnums) {
            // Inline function 'kotlin.text.lowercase' call
            // Inline function 'kotlin.js.asDynamic' call
            tmp = element_0.toLowerCase();
          } else {
            tmp = element_0;
          }
          buildDeserializationNamesMap$putOrThrow(builder, _this__u8e3s4, tmp, i);
        }
      }
      var tmp_0;
      if (useLowercaseEnums) {
        // Inline function 'kotlin.text.lowercase' call
        // Inline function 'kotlin.js.asDynamic' call
        tmp_0 = _this__u8e3s4.wm(i).toLowerCase();
      } else if (!(strategyForClasses == null)) {
        tmp_0 = strategyForClasses.o19(_this__u8e3s4, i, _this__u8e3s4.wm(i));
      } else {
        tmp_0 = null;
      }
      var nameToPut = tmp_0;
      if (nameToPut == null)
        null;
      else {
        // Inline function 'kotlin.let' call
        // Inline function 'kotlin.contracts.contract' call
        buildDeserializationNamesMap$putOrThrow(builder, _this__u8e3s4, nameToPut, i);
      }
    }
     while (inductionVariable < last);
  // Inline function 'kotlin.collections.ifEmpty' call
  // Inline function 'kotlin.contracts.contract' call
  var tmp_1;
  if (builder.r()) {
    // Inline function 'kotlinx.serialization.json.internal.buildDeserializationNamesMap.<anonymous>' call
    tmp_1 = emptyMap();
  } else {
    tmp_1 = builder;
  }
  return tmp_1;
}
function buildDeserializationNamesMap$putOrThrow(_this__u8e3s4, $this_buildDeserializationNamesMap, name, index) {
  var entity = equals($this_buildDeserializationNamesMap.sm(), ENUM_getInstance()) ? 'enum value' : 'property';
  // Inline function 'kotlin.collections.contains' call
  // Inline function 'kotlin.collections.containsKey' call
  if ((isInterface(_this__u8e3s4, KtMap) ? _this__u8e3s4 : THROW_CCE()).b2(name)) {
    throw new JsonException("The suggested name '" + name + "' for " + entity + ' ' + $this_buildDeserializationNamesMap.wm(index) + ' is already one of the names for ' + entity + ' ' + ($this_buildDeserializationNamesMap.wm(getValue(_this__u8e3s4, name)) + ' in ' + toString($this_buildDeserializationNamesMap)));
  }
  // Inline function 'kotlin.collections.set' call
  _this__u8e3s4.l2(name, index);
}
function deserializationNamesMap$lambda($descriptor, $this_deserializationNamesMap) {
  return function () {
    return buildDeserializationNamesMap($descriptor, $this_deserializationNamesMap);
  };
}
function serializationNamesIndices$lambda($this_serializationNamesIndices, $strategy) {
  return function () {
    var tmp = 0;
    var tmp_0 = $this_serializationNamesIndices.um();
    // Inline function 'kotlin.arrayOfNulls' call
    var tmp_1 = fillArrayVal(Array(tmp_0), null);
    while (tmp < tmp_0) {
      var tmp_2 = tmp;
      var baseName = $this_serializationNamesIndices.wm(tmp_2);
      tmp_1[tmp_2] = $strategy.o19($this_serializationNamesIndices, tmp_2, baseName);
      tmp = tmp + 1 | 0;
    }
    return tmp_1;
  };
}
var properties_initialized_JsonNamesMap_kt_ljpf42;
function _init_properties_JsonNamesMap_kt__cbbp0k() {
  if (!properties_initialized_JsonNamesMap_kt_ljpf42) {
    properties_initialized_JsonNamesMap_kt_ljpf42 = true;
    JsonDeserializationNamesKey = new Key();
    JsonSerializationNamesKey = new Key();
  }
}
function Tombstone() {
}
var Tombstone_instance;
function Tombstone_getInstance() {
  return Tombstone_instance;
}
function resize($this) {
  var newSize = imul($this.r19_1, 2);
  $this.p19_1 = copyOf($this.p19_1, newSize);
  $this.q19_1 = copyOf_0($this.q19_1, newSize);
}
function JsonPath() {
  var tmp = this;
  // Inline function 'kotlin.arrayOfNulls' call
  tmp.p19_1 = fillArrayVal(Array(8), null);
  var tmp_0 = this;
  var tmp_1 = 0;
  var tmp_2 = new Int32Array(8);
  while (tmp_1 < 8) {
    tmp_2[tmp_1] = -1;
    tmp_1 = tmp_1 + 1 | 0;
  }
  tmp_0.q19_1 = tmp_2;
  this.r19_1 = -1;
}
protoOf(JsonPath).s19 = function (sd) {
  this.r19_1 = this.r19_1 + 1 | 0;
  var depth = this.r19_1;
  if (depth === this.p19_1.length) {
    resize(this);
  }
  this.p19_1[depth] = sd;
};
protoOf(JsonPath).t19 = function (index) {
  this.q19_1[this.r19_1] = index;
};
protoOf(JsonPath).u19 = function (key) {
  var tmp;
  if (!(this.q19_1[this.r19_1] === -2)) {
    this.r19_1 = this.r19_1 + 1 | 0;
    tmp = this.r19_1 === this.p19_1.length;
  } else {
    tmp = false;
  }
  if (tmp) {
    resize(this);
  }
  this.p19_1[this.r19_1] = key;
  this.q19_1[this.r19_1] = -2;
};
protoOf(JsonPath).v19 = function () {
  if (this.q19_1[this.r19_1] === -2) {
    this.p19_1[this.r19_1] = Tombstone_instance;
  }
};
protoOf(JsonPath).w19 = function () {
  var depth = this.r19_1;
  if (this.q19_1[depth] === -2) {
    this.q19_1[depth] = -1;
    this.r19_1 = this.r19_1 - 1 | 0;
  }
  if (!(this.r19_1 === -1)) {
    this.r19_1 = this.r19_1 - 1 | 0;
  }
};
protoOf(JsonPath).x19 = function () {
  // Inline function 'kotlin.text.buildString' call
  // Inline function 'kotlin.contracts.contract' call
  // Inline function 'kotlin.apply' call
  var this_0 = StringBuilder_init_$Create$();
  // Inline function 'kotlin.contracts.contract' call
  // Inline function 'kotlinx.serialization.json.internal.JsonPath.getPath.<anonymous>' call
  this_0.c8('$');
  // Inline function 'kotlin.repeat' call
  var times = this.r19_1 + 1 | 0;
  // Inline function 'kotlin.contracts.contract' call
  var inductionVariable = 0;
  if (inductionVariable < times)
    do {
      var index = inductionVariable;
      inductionVariable = inductionVariable + 1 | 0;
      // Inline function 'kotlinx.serialization.json.internal.JsonPath.getPath.<anonymous>.<anonymous>' call
      var element = this.p19_1[index];
      if (!(element == null) ? isInterface(element, SerialDescriptor) : false) {
        if (equals(element.sm(), LIST_getInstance())) {
          if (!(this.q19_1[index] === -1)) {
            this_0.c8('[');
            this_0.xa(this.q19_1[index]);
            this_0.c8(']');
          }
        } else {
          var idx = this.q19_1[index];
          if (idx >= 0) {
            this_0.c8('.');
            this_0.c8(element.wm(idx));
          }
        }
      } else {
        if (!(element === Tombstone_instance)) {
          this_0.c8('[');
          this_0.c8("'");
          this_0.b8(element);
          this_0.c8("'");
          this_0.c8(']');
        }
      }
    }
     while (inductionVariable < times);
  return this_0.toString();
};
protoOf(JsonPath).toString = function () {
  return this.x19();
};
function encodeByWriter(json, writer, serializer, value) {
  var tmp = WriteMode_OBJ_getInstance();
  // Inline function 'kotlin.arrayOfNulls' call
  var size = get_entries().p();
  var tmp$ret$0 = fillArrayVal(Array(size), null);
  var encoder = StreamingJsonEncoder_init_$Create$(writer, json, tmp, tmp$ret$0);
  encoder.bq(serializer, value);
}
function readObject($this) {
  // Inline function 'kotlinx.serialization.json.internal.JsonTreeReader.readObjectImpl' call
  var lastToken = $this.h1a_1.l1a(6);
  if ($this.h1a_1.m1a() === 4) {
    $this.h1a_1.k19('Unexpected leading comma');
  }
  // Inline function 'kotlin.collections.linkedMapOf' call
  var result = LinkedHashMap_init_$Create$();
  $l$loop: while ($this.h1a_1.n1a()) {
    var key = $this.i1a_1 ? $this.h1a_1.p1a() : $this.h1a_1.o1a();
    $this.h1a_1.l1a(5);
    // Inline function 'kotlinx.serialization.json.internal.JsonTreeReader.readObject.<anonymous>' call
    var element = $this.q1a();
    // Inline function 'kotlin.collections.set' call
    result.l2(key, element);
    lastToken = $this.h1a_1.r1a();
    var tmp0_subject = lastToken;
    if (tmp0_subject !== 4)
      if (tmp0_subject === 7)
        break $l$loop;
      else {
        $this.h1a_1.k19('Expected end of the object or comma');
      }
  }
  if (lastToken === 6) {
    $this.h1a_1.l1a(7);
  } else if (lastToken === 4) {
    if (!$this.j1a_1) {
      invalidTrailingComma($this.h1a_1);
    }
    $this.h1a_1.l1a(7);
  }
  return new JsonObject(result);
}
function readObject_0(_this__u8e3s4, $this, $completion) {
  var tmp = new $readObjectCOROUTINE$0($this, _this__u8e3s4, $completion);
  tmp.s8_1 = Unit_instance;
  tmp.t8_1 = null;
  return tmp.y8();
}
function readArray($this) {
  var lastToken = $this.h1a_1.r1a();
  if ($this.h1a_1.m1a() === 4) {
    $this.h1a_1.k19('Unexpected leading comma');
  }
  // Inline function 'kotlin.collections.arrayListOf' call
  var result = ArrayList_init_$Create$();
  while ($this.h1a_1.n1a()) {
    var element = $this.q1a();
    result.h(element);
    lastToken = $this.h1a_1.r1a();
    if (!(lastToken === 4)) {
      // Inline function 'kotlinx.serialization.json.internal.AbstractJsonLexer.require' call
      var this_0 = $this.h1a_1;
      var condition = lastToken === 9;
      var position = this_0.e15_1;
      if (!condition) {
        // Inline function 'kotlinx.serialization.json.internal.JsonTreeReader.readArray.<anonymous>' call
        var tmp$ret$1 = 'Expected end of the array or comma';
        this_0.k19(tmp$ret$1, position);
      }
    }
  }
  if (lastToken === 8) {
    $this.h1a_1.l1a(9);
  } else if (lastToken === 4) {
    if (!$this.j1a_1) {
      invalidTrailingComma($this.h1a_1, 'array');
    }
    $this.h1a_1.l1a(9);
  }
  return new JsonArray(result);
}
function readValue($this, isString) {
  var tmp;
  if ($this.i1a_1 || !isString) {
    tmp = $this.h1a_1.p1a();
  } else {
    tmp = $this.h1a_1.o1a();
  }
  var string = tmp;
  if (!isString && string === 'null')
    return JsonNull_getInstance();
  return new JsonLiteral(string, isString);
}
function readDeepRecursive($this) {
  return invoke(new DeepRecursiveFunction(JsonTreeReader$readDeepRecursive$slambda_0($this, null)), Unit_instance);
}
function JsonTreeReader$readDeepRecursive$slambda(this$0, resultContinuation) {
  this.o1b_1 = this$0;
  CoroutineImpl.call(this, resultContinuation);
}
protoOf(JsonTreeReader$readDeepRecursive$slambda).t1b = function ($this$DeepRecursiveFunction, it, $completion) {
  var tmp = this.u1b($this$DeepRecursiveFunction, it, $completion);
  tmp.s8_1 = Unit_instance;
  tmp.t8_1 = null;
  return tmp.y8();
};
protoOf(JsonTreeReader$readDeepRecursive$slambda).e9 = function (p1, p2, $completion) {
  var tmp = p1 instanceof DeepRecursiveScope ? p1 : THROW_CCE();
  return this.t1b(tmp, p2 instanceof Unit ? p2 : THROW_CCE(), $completion);
};
protoOf(JsonTreeReader$readDeepRecursive$slambda).y8 = function () {
  var suspendResult = this.s8_1;
  $sm: do
    try {
      var tmp = this.q8_1;
      switch (tmp) {
        case 0:
          this.r8_1 = 3;
          this.r1b_1 = this.o1b_1.h1a_1.m1a();
          if (this.r1b_1 === 1) {
            this.s1b_1 = readValue(this.o1b_1, true);
            this.q8_1 = 2;
            continue $sm;
          } else {
            if (this.r1b_1 === 0) {
              this.s1b_1 = readValue(this.o1b_1, false);
              this.q8_1 = 2;
              continue $sm;
            } else {
              if (this.r1b_1 === 6) {
                this.q8_1 = 1;
                suspendResult = readObject_0(this.p1b_1, this.o1b_1, this);
                if (suspendResult === get_COROUTINE_SUSPENDED()) {
                  return suspendResult;
                }
                continue $sm;
              } else {
                if (this.r1b_1 === 8) {
                  this.s1b_1 = readArray(this.o1b_1);
                  this.q8_1 = 2;
                  continue $sm;
                } else {
                  var tmp_0 = this;
                  this.o1b_1.h1a_1.k19("Can't begin reading element, unexpected token");
                }
              }
            }
          }

          break;
        case 1:
          this.s1b_1 = suspendResult;
          this.q8_1 = 2;
          continue $sm;
        case 2:
          return this.s1b_1;
        case 3:
          throw this.t8_1;
      }
    } catch ($p) {
      var e = $p;
      if (this.r8_1 === 3) {
        throw e;
      } else {
        this.q8_1 = this.r8_1;
        this.t8_1 = e;
      }
    }
   while (true);
};
protoOf(JsonTreeReader$readDeepRecursive$slambda).u1b = function ($this$DeepRecursiveFunction, it, completion) {
  var i = new JsonTreeReader$readDeepRecursive$slambda(this.o1b_1, completion);
  i.p1b_1 = $this$DeepRecursiveFunction;
  i.q1b_1 = it;
  return i;
};
function JsonTreeReader$readDeepRecursive$slambda_0(this$0, resultContinuation) {
  var i = new JsonTreeReader$readDeepRecursive$slambda(this$0, resultContinuation);
  var l = function ($this$DeepRecursiveFunction, it, $completion) {
    return i.t1b($this$DeepRecursiveFunction, it, $completion);
  };
  l.$arity = 2;
  return l;
}
function $readObjectCOROUTINE$0(_this__u8e3s4, _this__u8e3s4_0, resultContinuation) {
  CoroutineImpl.call(this, resultContinuation);
  this.a1b_1 = _this__u8e3s4;
  this.b1b_1 = _this__u8e3s4_0;
}
protoOf($readObjectCOROUTINE$0).y8 = function () {
  var suspendResult = this.s8_1;
  $sm: do
    try {
      var tmp = this.q8_1;
      switch (tmp) {
        case 0:
          this.r8_1 = 5;
          var tmp_0 = this;
          tmp_0.c1b_1 = this.a1b_1;
          this.d1b_1 = this.c1b_1.h1a_1.l1a(6);
          if (this.c1b_1.h1a_1.m1a() === 4) {
            this.c1b_1.h1a_1.k19('Unexpected leading comma');
          }

          var tmp_1 = this;
          tmp_1.e1b_1 = LinkedHashMap_init_$Create$();
          this.q8_1 = 1;
          continue $sm;
        case 1:
          if (!this.c1b_1.h1a_1.n1a()) {
            this.q8_1 = 4;
            continue $sm;
          }

          this.f1b_1 = this.c1b_1.i1a_1 ? this.c1b_1.h1a_1.p1a() : this.c1b_1.h1a_1.o1a();
          this.c1b_1.h1a_1.l1a(5);
          this.q8_1 = 2;
          suspendResult = this.b1b_1.ri(Unit_instance, this);
          if (suspendResult === get_COROUTINE_SUSPENDED()) {
            return suspendResult;
          }

          continue $sm;
        case 2:
          var element = suspendResult;
          var this_0 = this.e1b_1;
          var key = this.f1b_1;
          this_0.l2(key, element);
          this.d1b_1 = this.c1b_1.h1a_1.r1a();
          var tmp0_subject = this.d1b_1;
          if (tmp0_subject === 4) {
            this.q8_1 = 3;
            continue $sm;
          } else {
            if (tmp0_subject === 7) {
              this.q8_1 = 4;
              continue $sm;
            } else {
              this.c1b_1.h1a_1.k19('Expected end of the object or comma');
            }
          }

          break;
        case 3:
          this.q8_1 = 1;
          continue $sm;
        case 4:
          if (this.d1b_1 === 6) {
            this.c1b_1.h1a_1.l1a(7);
          } else if (this.d1b_1 === 4) {
            if (!this.c1b_1.j1a_1) {
              invalidTrailingComma(this.c1b_1.h1a_1);
            }
            this.c1b_1.h1a_1.l1a(7);
          }

          return new JsonObject(this.e1b_1);
        case 5:
          throw this.t8_1;
      }
    } catch ($p) {
      var e = $p;
      if (this.r8_1 === 5) {
        throw e;
      } else {
        this.q8_1 = this.r8_1;
        this.t8_1 = e;
      }
    }
   while (true);
};
function JsonTreeReader(configuration, lexer) {
  this.h1a_1 = lexer;
  this.i1a_1 = configuration.e16_1;
  this.j1a_1 = configuration.q16_1;
  this.k1a_1 = 0;
}
protoOf(JsonTreeReader).q1a = function () {
  var token = this.h1a_1.m1a();
  var tmp;
  if (token === 1) {
    tmp = readValue(this, true);
  } else if (token === 0) {
    tmp = readValue(this, false);
  } else if (token === 6) {
    var tmp_0;
    this.k1a_1 = this.k1a_1 + 1 | 0;
    if (this.k1a_1 === 200) {
      tmp_0 = readDeepRecursive(this);
    } else {
      tmp_0 = readObject(this);
    }
    var result = tmp_0;
    this.k1a_1 = this.k1a_1 - 1 | 0;
    tmp = result;
  } else if (token === 8) {
    tmp = readArray(this);
  } else {
    this.h1a_1.k19('Cannot read Json element because of unexpected ' + tokenDescription(token));
  }
  return tmp;
};
function classDiscriminator(_this__u8e3s4, json) {
  var _iterator__ex2g4s = _this__u8e3s4.vm().m();
  while (_iterator__ex2g4s.n()) {
    var annotation = _iterator__ex2g4s.o();
    if (annotation instanceof JsonClassDiscriminator)
      return annotation.v1b_1;
  }
  return json.o14_1.l16_1;
}
function validateIfSealed(serializer, actualSerializer, classDiscriminator) {
  if (!(serializer instanceof SealedClassSerializer))
    return Unit_instance;
  if (jsonCachedSerialNames(actualSerializer.nl()).u(classDiscriminator)) {
    var baseName = serializer.nl().rm();
    var actualName = actualSerializer.nl().rm();
    // Inline function 'kotlin.error' call
    var message = "Sealed class '" + actualName + "' cannot be serialized as base class '" + baseName + "' because" + (" it has property name that conflicts with JSON class discriminator '" + classDiscriminator + "'. ") + 'You can either change class discriminator in JsonConfiguration, ' + 'rename property with @SerialName annotation or fall back to array polymorphism';
    throw IllegalStateException_init_$Create$(toString(message));
  }
}
function checkKind(kind) {
  if (kind instanceof ENUM) {
    // Inline function 'kotlin.error' call
    var message = "Enums cannot be serialized polymorphically with 'type' parameter. You can use 'JsonBuilder.useArrayPolymorphism' instead";
    throw IllegalStateException_init_$Create$(toString(message));
  }
  if (kind instanceof PrimitiveKind) {
    // Inline function 'kotlin.error' call
    var message_0 = "Primitives cannot be serialized polymorphically with 'type' parameter. You can use 'JsonBuilder.useArrayPolymorphism' instead";
    throw IllegalStateException_init_$Create$(toString(message_0));
  }
  if (kind instanceof PolymorphicKind) {
    // Inline function 'kotlin.error' call
    var message_1 = 'Actual serializer for polymorphic cannot be polymorphic itself';
    throw IllegalStateException_init_$Create$(toString(message_1));
  }
}
function validateIfSealed$accessor$iffjvx(serializer, actualSerializer, classDiscriminator) {
  return validateIfSealed(serializer, actualSerializer, classDiscriminator);
}
function checkKind_0($this, descriptor, actualClass) {
  var kind = descriptor.sm();
  var tmp;
  if (kind instanceof PolymorphicKind) {
    tmp = true;
  } else {
    tmp = equals(kind, CONTEXTUAL_getInstance());
  }
  if (tmp) {
    throw IllegalArgumentException_init_$Create$('Serializer for ' + actualClass.j9() + " can't be registered as a subclass for polymorphic serialization " + ('because its kind ' + kind.toString() + ' is not concrete. To work with multiple hierarchies, register it as a base class.'));
  }
  if ($this.w1b_1)
    return Unit_instance;
  var tmp_0;
  var tmp_1;
  if (equals(kind, LIST_getInstance()) || equals(kind, MAP_getInstance())) {
    tmp_1 = true;
  } else {
    tmp_1 = kind instanceof PrimitiveKind;
  }
  if (tmp_1) {
    tmp_0 = true;
  } else {
    tmp_0 = kind instanceof ENUM;
  }
  if (tmp_0) {
    throw IllegalArgumentException_init_$Create$('Serializer for ' + actualClass.j9() + ' of kind ' + kind.toString() + ' cannot be serialized polymorphically with class discriminator.');
  }
}
function checkDiscriminatorCollisions($this, descriptor, actualClass) {
  var inductionVariable = 0;
  var last = descriptor.um();
  if (inductionVariable < last)
    do {
      var i = inductionVariable;
      inductionVariable = inductionVariable + 1 | 0;
      var name = descriptor.wm(i);
      if (name === $this.x1b_1) {
        throw IllegalArgumentException_init_$Create$('Polymorphic serializer for ' + toString(actualClass) + " has property '" + name + "' that conflicts " + 'with JSON class discriminator. You can either change class discriminator in JsonConfiguration, ' + 'rename property with @SerialName annotation ' + 'or fall back to array polymorphism');
      }
    }
     while (inductionVariable < last);
}
function PolymorphismValidator(useArrayPolymorphism, discriminator) {
  this.w1b_1 = useArrayPolymorphism;
  this.x1b_1 = discriminator;
}
protoOf(PolymorphismValidator).f14 = function (kClass, provider) {
};
protoOf(PolymorphismValidator).i14 = function (baseClass, actualClass, actualSerializer) {
  var descriptor = actualSerializer.nl();
  checkKind_0(this, descriptor, actualClass);
  if (!this.w1b_1) {
    checkDiscriminatorCollisions(this, descriptor, actualClass);
  }
};
protoOf(PolymorphismValidator).j14 = function (baseClass, defaultSerializerProvider) {
};
protoOf(PolymorphismValidator).k14 = function (baseClass, defaultDeserializerProvider) {
};
function Key() {
}
function DescriptorSchemaCache() {
  this.l19_1 = createMapForCache(16);
}
protoOf(DescriptorSchemaCache).y1b = function (descriptor, key, value) {
  // Inline function 'kotlin.collections.set' call
  // Inline function 'kotlin.collections.getOrPut' call
  var this_0 = this.l19_1;
  var value_0 = this_0.d2(descriptor);
  var tmp;
  if (value_0 == null) {
    // Inline function 'kotlinx.serialization.json.internal.DescriptorSchemaCache.set.<anonymous>' call
    var answer = createMapForCache(2);
    this_0.l2(descriptor, answer);
    tmp = answer;
  } else {
    tmp = value_0;
  }
  var this_1 = tmp;
  var key_0 = key instanceof Key ? key : THROW_CCE();
  var value_1 = !(value == null) ? value : THROW_CCE();
  this_1.l2(key_0, value_1);
};
protoOf(DescriptorSchemaCache).m19 = function (descriptor, key, defaultValue) {
  var tmp0_safe_receiver = this.z1b(descriptor, key);
  if (tmp0_safe_receiver == null)
    null;
  else {
    // Inline function 'kotlin.let' call
    // Inline function 'kotlin.contracts.contract' call
    return tmp0_safe_receiver;
  }
  var value = defaultValue();
  this.y1b(descriptor, key, value);
  return value;
};
protoOf(DescriptorSchemaCache).z1b = function (descriptor, key) {
  var tmp0_safe_receiver = this.l19_1.d2(descriptor);
  var tmp;
  if (tmp0_safe_receiver == null) {
    tmp = null;
  } else {
    tmp = tmp0_safe_receiver.d2(key instanceof Key ? key : THROW_CCE());
  }
  var tmp_0 = tmp;
  return !(tmp_0 == null) ? tmp_0 : null;
};
function DiscriminatorHolder(discriminatorToSkip) {
  this.a1c_1 = discriminatorToSkip;
}
function trySkip(_this__u8e3s4, $this, unknownKey) {
  if (_this__u8e3s4 == null)
    return false;
  if (_this__u8e3s4.a1c_1 === unknownKey) {
    _this__u8e3s4.a1c_1 = null;
    return true;
  }
  return false;
}
function skipLeftoverElements($this, descriptor) {
  while (!($this.bp(descriptor) === -1)) {
  }
}
function checkLeadingComma($this) {
  if ($this.y14_1.m1a() === 4) {
    $this.y14_1.k19('Unexpected leading comma');
  }
}
function decodeMapIndex($this) {
  var hasComma = false;
  var decodingKey = !(($this.a15_1 % 2 | 0) === 0);
  if (decodingKey) {
    if (!($this.a15_1 === -1)) {
      hasComma = $this.y14_1.c1c();
    }
  } else {
    $this.y14_1.b1c(_Char___init__impl__6a9atx(58));
  }
  var tmp;
  if ($this.y14_1.n1a()) {
    if (decodingKey) {
      if ($this.a15_1 === -1) {
        // Inline function 'kotlinx.serialization.json.internal.AbstractJsonLexer.require' call
        var this_0 = $this.y14_1;
        var condition = !hasComma;
        var position = this_0.e15_1;
        if (!condition) {
          // Inline function 'kotlinx.serialization.json.internal.StreamingJsonDecoder.decodeMapIndex.<anonymous>' call
          var tmp$ret$0 = 'Unexpected leading comma';
          this_0.k19(tmp$ret$0, position);
        }
      } else {
        // Inline function 'kotlinx.serialization.json.internal.AbstractJsonLexer.require' call
        var this_1 = $this.y14_1;
        var condition_0 = hasComma;
        var position_0 = this_1.e15_1;
        if (!condition_0) {
          // Inline function 'kotlinx.serialization.json.internal.StreamingJsonDecoder.decodeMapIndex.<anonymous>' call
          var tmp$ret$1 = 'Expected comma after the key-value pair';
          this_1.k19(tmp$ret$1, position_0);
        }
      }
    }
    $this.a15_1 = $this.a15_1 + 1 | 0;
    tmp = $this.a15_1;
  } else {
    if (hasComma && !$this.w14_1.o14_1.q16_1) {
      invalidTrailingComma($this.y14_1);
    }
    tmp = -1;
  }
  return tmp;
}
function coerceInputValue($this, descriptor, index) {
  var tmp$ret$1;
  $l$block_2: {
    // Inline function 'kotlinx.serialization.json.internal.tryCoerceValue' call
    var this_0 = $this.w14_1;
    var isOptional = descriptor.an(index);
    var elementDescriptor = descriptor.zm(index);
    var tmp;
    if (isOptional && !elementDescriptor.nm()) {
      // Inline function 'kotlinx.serialization.json.internal.StreamingJsonDecoder.coerceInputValue.<anonymous>' call
      tmp = $this.y14_1.d1c(true);
    } else {
      tmp = false;
    }
    if (tmp) {
      tmp$ret$1 = true;
      break $l$block_2;
    }
    if (equals(elementDescriptor.sm(), ENUM_getInstance())) {
      var tmp_0;
      if (elementDescriptor.nm()) {
        // Inline function 'kotlinx.serialization.json.internal.StreamingJsonDecoder.coerceInputValue.<anonymous>' call
        tmp_0 = $this.y14_1.d1c(false);
      } else {
        tmp_0 = false;
      }
      if (tmp_0) {
        tmp$ret$1 = false;
        break $l$block_2;
      }
      // Inline function 'kotlinx.serialization.json.internal.StreamingJsonDecoder.coerceInputValue.<anonymous>' call
      var tmp0_elvis_lhs = $this.y14_1.e1c($this.c15_1.e16_1);
      var tmp_1;
      if (tmp0_elvis_lhs == null) {
        tmp$ret$1 = false;
        break $l$block_2;
      } else {
        tmp_1 = tmp0_elvis_lhs;
      }
      var enumValue = tmp_1;
      var enumIndex = getJsonNameIndex(elementDescriptor, this_0, enumValue);
      var coerceToNull = !this_0.o14_1.h16_1 && elementDescriptor.nm();
      if (enumIndex === -3 && (isOptional || coerceToNull)) {
        // Inline function 'kotlinx.serialization.json.internal.StreamingJsonDecoder.coerceInputValue.<anonymous>' call
        $this.y14_1.o1a();
        tmp$ret$1 = true;
        break $l$block_2;
      }
    }
    tmp$ret$1 = false;
  }
  return tmp$ret$1;
}
function decodeObjectIndex($this, descriptor) {
  var hasComma = $this.y14_1.c1c();
  while ($this.y14_1.n1a()) {
    hasComma = false;
    var key = decodeStringKey($this);
    $this.y14_1.b1c(_Char___init__impl__6a9atx(58));
    var index = getJsonNameIndex(descriptor, $this.w14_1, key);
    var tmp;
    if (!(index === -3)) {
      var tmp_0;
      if ($this.c15_1.j16_1 && coerceInputValue($this, descriptor, index)) {
        hasComma = $this.y14_1.c1c();
        tmp_0 = false;
      } else {
        var tmp0_safe_receiver = $this.d15_1;
        if (tmp0_safe_receiver == null)
          null;
        else {
          tmp0_safe_receiver.h19(index);
        }
        return index;
      }
      tmp = tmp_0;
    } else {
      tmp = true;
    }
    var isUnknown = tmp;
    if (isUnknown) {
      hasComma = handleUnknown($this, key);
    }
  }
  if (hasComma && !$this.w14_1.o14_1.q16_1) {
    invalidTrailingComma($this.y14_1);
  }
  var tmp1_safe_receiver = $this.d15_1;
  var tmp2_elvis_lhs = tmp1_safe_receiver == null ? null : tmp1_safe_receiver.i19();
  return tmp2_elvis_lhs == null ? -1 : tmp2_elvis_lhs;
}
function handleUnknown($this, key) {
  if ($this.c15_1.d16_1 || trySkip($this.b15_1, $this, key)) {
    $this.y14_1.g1c($this.c15_1.e16_1);
  } else {
    $this.y14_1.f1c(key);
  }
  return $this.y14_1.c1c();
}
function decodeListIndex($this) {
  var hasComma = $this.y14_1.c1c();
  var tmp;
  if ($this.y14_1.n1a()) {
    if (!($this.a15_1 === -1) && !hasComma) {
      $this.y14_1.k19('Expected end of the array or comma');
    }
    $this.a15_1 = $this.a15_1 + 1 | 0;
    tmp = $this.a15_1;
  } else {
    if (hasComma && !$this.w14_1.o14_1.q16_1) {
      invalidTrailingComma($this.y14_1, 'array');
    }
    tmp = -1;
  }
  return tmp;
}
function decodeStringKey($this) {
  var tmp;
  if ($this.c15_1.e16_1) {
    tmp = $this.y14_1.i1c();
  } else {
    tmp = $this.y14_1.h1c();
  }
  return tmp;
}
function StreamingJsonDecoder(json, mode, lexer, descriptor, discriminatorHolder) {
  AbstractDecoder.call(this);
  this.w14_1 = json;
  this.x14_1 = mode;
  this.y14_1 = lexer;
  this.z14_1 = this.w14_1.zo();
  this.a15_1 = -1;
  this.b15_1 = discriminatorHolder;
  this.c15_1 = this.w14_1.o14_1;
  this.d15_1 = this.c15_1.h16_1 ? null : new JsonElementMarker(descriptor);
}
protoOf(StreamingJsonDecoder).t16 = function () {
  return this.w14_1;
};
protoOf(StreamingJsonDecoder).zo = function () {
  return this.z14_1;
};
protoOf(StreamingJsonDecoder).u16 = function () {
  return (new JsonTreeReader(this.w14_1.o14_1, this.y14_1)).q1a();
};
protoOf(StreamingJsonDecoder).jo = function (deserializer) {
  try {
    var tmp;
    if (!(deserializer instanceof AbstractPolymorphicSerializer)) {
      tmp = true;
    } else {
      tmp = this.w14_1.o14_1.k16_1;
    }
    if (tmp) {
      return deserializer.pl(this);
    }
    var discriminator = classDiscriminator(deserializer.nl(), this.w14_1);
    var tmp0_elvis_lhs = this.y14_1.j1c(discriminator, this.c15_1.e16_1);
    var tmp_0;
    if (tmp0_elvis_lhs == null) {
      var tmp$ret$0;
      $l$block: {
        // Inline function 'kotlinx.serialization.json.internal.decodeSerializableValuePolymorphic' call
        var deserializer_0 = isInterface(deserializer, DeserializationStrategy) ? deserializer : THROW_CCE();
        var tmp_1;
        if (!(deserializer_0 instanceof AbstractPolymorphicSerializer)) {
          tmp_1 = true;
        } else {
          tmp_1 = this.t16().o14_1.k16_1;
        }
        if (tmp_1) {
          tmp$ret$0 = deserializer_0.pl(this);
          break $l$block;
        }
        var discriminator_0 = classDiscriminator(deserializer_0.nl(), this.t16());
        // Inline function 'kotlinx.serialization.json.internal.cast' call
        var value = this.u16();
        var serialName = deserializer_0.nl().rm();
        if (!(value instanceof JsonObject)) {
          var tmp_2 = getKClass(JsonObject).j9();
          var tmp_3 = getKClassFromExpression(value).j9();
          // Inline function 'kotlinx.serialization.json.internal.StreamingJsonDecoder.decodeSerializableValue.<anonymous>' call
          var tmp$ret$1 = this.y14_1.f15_1.x19();
          throw JsonDecodingException_0(-1, 'Expected ' + tmp_2 + ', but had ' + tmp_3 + ' as the serialized body of ' + serialName + ' at element: ' + tmp$ret$1, toString(value));
        }
        var jsonTree = value;
        var tmp0_safe_receiver = jsonTree.ic(discriminator_0);
        var tmp1_safe_receiver = tmp0_safe_receiver == null ? null : get_jsonPrimitive(tmp0_safe_receiver);
        var type = tmp1_safe_receiver == null ? null : get_contentOrNull(tmp1_safe_receiver);
        var tmp_4;
        try {
          tmp_4 = findPolymorphicSerializer(deserializer_0, this, type);
        } catch ($p) {
          var tmp_5;
          if ($p instanceof SerializationException) {
            var it = $p;
            throw JsonDecodingException_0(-1, ensureNotNull(it.message), jsonTree.toString());
          } else {
            throw $p;
          }
        }
        var tmp_6 = tmp_4;
        var actualSerializer = isInterface(tmp_6, DeserializationStrategy) ? tmp_6 : THROW_CCE();
        tmp$ret$0 = readPolymorphicJson(this.t16(), discriminator_0, jsonTree, actualSerializer);
      }
      return tmp$ret$0;
    } else {
      tmp_0 = tmp0_elvis_lhs;
    }
    var type_0 = tmp_0;
    var tmp_7;
    try {
      tmp_7 = findPolymorphicSerializer(deserializer, this, type_0);
    } catch ($p) {
      var tmp_8;
      if ($p instanceof SerializationException) {
        var it_0 = $p;
        var message = removeSuffix(substringBefore(ensureNotNull(it_0.message), _Char___init__impl__6a9atx(10)), '.');
        var hint = substringAfter(ensureNotNull(it_0.message), _Char___init__impl__6a9atx(10), '');
        this.y14_1.k19(message, VOID, hint);
      } else {
        throw $p;
      }
      tmp_7 = tmp_8;
    }
    var tmp_9 = tmp_7;
    var actualSerializer_0 = isInterface(tmp_9, DeserializationStrategy) ? tmp_9 : THROW_CCE();
    this.b15_1 = new DiscriminatorHolder(discriminator);
    return actualSerializer_0.pl(this);
  } catch ($p) {
    if ($p instanceof MissingFieldException) {
      var e = $p;
      if (contains_0(ensureNotNull(e.message), 'at path'))
        throw e;
      throw new MissingFieldException(e.hm_1, plus(e.message, ' at path: ') + this.y14_1.f15_1.x19(), e);
    } else {
      throw $p;
    }
  }
};
protoOf(StreamingJsonDecoder).ko = function (descriptor) {
  var newMode = switchMode(this.w14_1, descriptor);
  this.y14_1.f15_1.s19(descriptor);
  this.y14_1.b1c(newMode.m1c_1);
  checkLeadingComma(this);
  var tmp;
  switch (newMode.p2_1) {
    case 1:
    case 2:
    case 3:
      tmp = new StreamingJsonDecoder(this.w14_1, newMode, this.y14_1, descriptor, this.b15_1);
      break;
    default:
      var tmp_0;
      if (this.x14_1.equals(newMode) && this.w14_1.o14_1.h16_1) {
        tmp_0 = this;
      } else {
        tmp_0 = new StreamingJsonDecoder(this.w14_1, newMode, this.y14_1, descriptor, this.b15_1);
      }

      tmp = tmp_0;
      break;
  }
  return tmp;
};
protoOf(StreamingJsonDecoder).lo = function (descriptor) {
  if (this.w14_1.o14_1.d16_1 && descriptor.um() === 0) {
    skipLeftoverElements(this, descriptor);
  }
  if (this.y14_1.c1c() && !this.w14_1.o14_1.q16_1) {
    invalidTrailingComma(this.y14_1, '');
  }
  this.y14_1.b1c(this.x14_1.n1c_1);
  this.y14_1.f15_1.w19();
};
protoOf(StreamingJsonDecoder).wn = function () {
  var tmp;
  var tmp0_safe_receiver = this.d15_1;
  var tmp1_elvis_lhs = tmp0_safe_receiver == null ? null : tmp0_safe_receiver.g19_1;
  if (!(tmp1_elvis_lhs == null ? false : tmp1_elvis_lhs)) {
    tmp = !this.y14_1.o1c();
  } else {
    tmp = false;
  }
  return tmp;
};
protoOf(StreamingJsonDecoder).xn = function () {
  return null;
};
protoOf(StreamingJsonDecoder).wo = function (descriptor, index, deserializer, previousValue) {
  var isMapKey = this.x14_1.equals(WriteMode_MAP_getInstance()) && (index & 1) === 0;
  if (isMapKey) {
    this.y14_1.f15_1.v19();
  }
  var value = protoOf(AbstractDecoder).wo.call(this, descriptor, index, deserializer, previousValue);
  if (isMapKey) {
    this.y14_1.f15_1.u19(value);
  }
  return value;
};
protoOf(StreamingJsonDecoder).bp = function (descriptor) {
  var index;
  switch (this.x14_1.p2_1) {
    case 0:
      index = decodeObjectIndex(this, descriptor);
      break;
    case 2:
      index = decodeMapIndex(this);
      break;
    default:
      index = decodeListIndex(this);
      break;
  }
  if (!this.x14_1.equals(WriteMode_MAP_getInstance())) {
    this.y14_1.f15_1.t19(index);
  }
  return index;
};
protoOf(StreamingJsonDecoder).yn = function () {
  return this.y14_1.p1c();
};
protoOf(StreamingJsonDecoder).zn = function () {
  var value = this.y14_1.i17();
  if (!value.equals(toLong(value.h3()))) {
    this.y14_1.k19("Failed to parse byte for input '" + value.toString() + "'");
  }
  return value.h3();
};
protoOf(StreamingJsonDecoder).ao = function () {
  var value = this.y14_1.i17();
  if (!value.equals(toLong(value.i3()))) {
    this.y14_1.k19("Failed to parse short for input '" + value.toString() + "'");
  }
  return value.i3();
};
protoOf(StreamingJsonDecoder).bo = function () {
  var value = this.y14_1.i17();
  if (!value.equals(toLong(value.g1()))) {
    this.y14_1.k19("Failed to parse int for input '" + value.toString() + "'");
  }
  return value.g1();
};
protoOf(StreamingJsonDecoder).co = function () {
  return this.y14_1.i17();
};
protoOf(StreamingJsonDecoder).do = function () {
  var tmp$ret$4;
  $l$block: {
    // Inline function 'kotlinx.serialization.json.internal.parseString' call
    var this_0 = this.y14_1;
    var input = this_0.p1a();
    try {
      // Inline function 'kotlinx.serialization.json.internal.StreamingJsonDecoder.decodeFloat.<anonymous>' call
      // Inline function 'kotlin.text.toFloat' call
      // Inline function 'kotlin.js.unsafeCast' call
      // Inline function 'kotlin.js.asDynamic' call
      tmp$ret$4 = toDouble(input);
      break $l$block;
    } catch ($p) {
      if ($p instanceof IllegalArgumentException) {
        var e = $p;
        this_0.k19("Failed to parse type '" + 'float' + "' for input '" + input + "'");
      } else {
        throw $p;
      }
    }
  }
  var result = tmp$ret$4;
  var specialFp = this.w14_1.o14_1.m16_1;
  if (specialFp || isFinite(result))
    return result;
  throwInvalidFloatingPointDecoded(this.y14_1, result);
};
protoOf(StreamingJsonDecoder).eo = function () {
  var tmp$ret$1;
  $l$block: {
    // Inline function 'kotlinx.serialization.json.internal.parseString' call
    var this_0 = this.y14_1;
    var input = this_0.p1a();
    try {
      // Inline function 'kotlinx.serialization.json.internal.StreamingJsonDecoder.decodeDouble.<anonymous>' call
      tmp$ret$1 = toDouble(input);
      break $l$block;
    } catch ($p) {
      if ($p instanceof IllegalArgumentException) {
        var e = $p;
        this_0.k19("Failed to parse type '" + 'double' + "' for input '" + input + "'");
      } else {
        throw $p;
      }
    }
  }
  var result = tmp$ret$1;
  var specialFp = this.w14_1.o14_1.m16_1;
  if (specialFp || isFinite_0(result))
    return result;
  throwInvalidFloatingPointDecoded(this.y14_1, result);
};
protoOf(StreamingJsonDecoder).fo = function () {
  var string = this.y14_1.p1a();
  if (!(string.length === 1)) {
    this.y14_1.k19("Expected single char, but got '" + string + "'");
  }
  return charSequenceGet(string, 0);
};
protoOf(StreamingJsonDecoder).go = function () {
  var tmp;
  if (this.c15_1.e16_1) {
    tmp = this.y14_1.i1c();
  } else {
    tmp = this.y14_1.o1a();
  }
  return tmp;
};
protoOf(StreamingJsonDecoder).ho = function (descriptor) {
  return get_isUnsignedNumber(descriptor) ? new JsonDecoderForUnsignedTypes(this.y14_1, this.w14_1) : protoOf(AbstractDecoder).ho.call(this, descriptor);
};
function JsonDecoderForUnsignedTypes(lexer, json) {
  AbstractDecoder.call(this);
  this.q1c_1 = lexer;
  this.r1c_1 = json.zo();
}
protoOf(JsonDecoderForUnsignedTypes).zo = function () {
  return this.r1c_1;
};
protoOf(JsonDecoderForUnsignedTypes).bp = function (descriptor) {
  var message = 'unsupported';
  throw IllegalStateException_init_$Create$(toString(message));
};
protoOf(JsonDecoderForUnsignedTypes).bo = function () {
  var tmp$ret$2;
  $l$block: {
    // Inline function 'kotlinx.serialization.json.internal.parseString' call
    var this_0 = this.q1c_1;
    var input = this_0.p1a();
    try {
      // Inline function 'kotlinx.serialization.json.internal.JsonDecoderForUnsignedTypes.decodeInt.<anonymous>' call
      // Inline function 'kotlin.UInt.toInt' call
      var this_1 = toUInt(input);
      tmp$ret$2 = _UInt___get_data__impl__f0vqqw(this_1);
      break $l$block;
    } catch ($p) {
      if ($p instanceof IllegalArgumentException) {
        var e = $p;
        this_0.k19("Failed to parse type '" + 'UInt' + "' for input '" + input + "'");
      } else {
        throw $p;
      }
    }
  }
  return tmp$ret$2;
};
protoOf(JsonDecoderForUnsignedTypes).co = function () {
  var tmp$ret$2;
  $l$block: {
    // Inline function 'kotlinx.serialization.json.internal.parseString' call
    var this_0 = this.q1c_1;
    var input = this_0.p1a();
    try {
      // Inline function 'kotlinx.serialization.json.internal.JsonDecoderForUnsignedTypes.decodeLong.<anonymous>' call
      // Inline function 'kotlin.ULong.toLong' call
      var this_1 = toULong(input);
      tmp$ret$2 = _ULong___get_data__impl__fggpzb(this_1);
      break $l$block;
    } catch ($p) {
      if ($p instanceof IllegalArgumentException) {
        var e = $p;
        this_0.k19("Failed to parse type '" + 'ULong' + "' for input '" + input + "'");
      } else {
        throw $p;
      }
    }
  }
  return tmp$ret$2;
};
protoOf(JsonDecoderForUnsignedTypes).zn = function () {
  var tmp$ret$2;
  $l$block: {
    // Inline function 'kotlinx.serialization.json.internal.parseString' call
    var this_0 = this.q1c_1;
    var input = this_0.p1a();
    try {
      // Inline function 'kotlinx.serialization.json.internal.JsonDecoderForUnsignedTypes.decodeByte.<anonymous>' call
      // Inline function 'kotlin.UByte.toByte' call
      var this_1 = toUByte(input);
      tmp$ret$2 = _UByte___get_data__impl__jof9qr(this_1);
      break $l$block;
    } catch ($p) {
      if ($p instanceof IllegalArgumentException) {
        var e = $p;
        this_0.k19("Failed to parse type '" + 'UByte' + "' for input '" + input + "'");
      } else {
        throw $p;
      }
    }
  }
  return tmp$ret$2;
};
protoOf(JsonDecoderForUnsignedTypes).ao = function () {
  var tmp$ret$2;
  $l$block: {
    // Inline function 'kotlinx.serialization.json.internal.parseString' call
    var this_0 = this.q1c_1;
    var input = this_0.p1a();
    try {
      // Inline function 'kotlinx.serialization.json.internal.JsonDecoderForUnsignedTypes.decodeShort.<anonymous>' call
      // Inline function 'kotlin.UShort.toShort' call
      var this_1 = toUShort(input);
      tmp$ret$2 = _UShort___get_data__impl__g0245(this_1);
      break $l$block;
    } catch ($p) {
      if ($p instanceof IllegalArgumentException) {
        var e = $p;
        this_0.k19("Failed to parse type '" + 'UShort' + "' for input '" + input + "'");
      } else {
        throw $p;
      }
    }
  }
  return tmp$ret$2;
};
function get_unsignedNumberDescriptors() {
  _init_properties_StreamingJsonEncoder_kt__pn1bsi();
  return unsignedNumberDescriptors;
}
var unsignedNumberDescriptors;
function StreamingJsonEncoder_init_$Init$(output, json, mode, modeReuseCache, $this) {
  StreamingJsonEncoder.call($this, Composer_0(output, json), json, mode, modeReuseCache);
  return $this;
}
function StreamingJsonEncoder_init_$Create$(output, json, mode, modeReuseCache) {
  return StreamingJsonEncoder_init_$Init$(output, json, mode, modeReuseCache, objectCreate(protoOf(StreamingJsonEncoder)));
}
function encodeTypeInfo($this, discriminator, serialName) {
  $this.y19_1.e18();
  $this.op(discriminator);
  $this.y19_1.h18(_Char___init__impl__6a9atx(58));
  $this.y19_1.g18();
  $this.op(serialName);
}
function StreamingJsonEncoder(composer, json, mode, modeReuseCache) {
  AbstractEncoder.call(this);
  this.y19_1 = composer;
  this.z19_1 = json;
  this.a1a_1 = mode;
  this.b1a_1 = modeReuseCache;
  this.c1a_1 = this.z19_1.zo();
  this.d1a_1 = this.z19_1.o14_1;
  this.e1a_1 = false;
  this.f1a_1 = null;
  this.g1a_1 = null;
  var i = this.a1a_1.p2_1;
  if (!(this.b1a_1 == null)) {
    if (!(this.b1a_1[i] === null) || !(this.b1a_1[i] === this)) {
      this.b1a_1[i] = this;
    }
  }
}
protoOf(StreamingJsonEncoder).t16 = function () {
  return this.z19_1;
};
protoOf(StreamingJsonEncoder).zo = function () {
  return this.c1a_1;
};
protoOf(StreamingJsonEncoder).gq = function (descriptor, index) {
  return this.d1a_1.c16_1;
};
protoOf(StreamingJsonEncoder).bq = function (serializer, value) {
  $l$block: {
    // Inline function 'kotlinx.serialization.json.internal.encodePolymorphically' call
    if (this.t16().o14_1.k16_1) {
      serializer.ol(this, value);
      break $l$block;
    }
    var isPolymorphicSerializer = serializer instanceof AbstractPolymorphicSerializer;
    var tmp;
    if (isPolymorphicSerializer) {
      tmp = !this.t16().o14_1.s16_1.equals(ClassDiscriminatorMode_NONE_getInstance());
    } else {
      var tmp_0;
      switch (this.t16().o14_1.s16_1.p2_1) {
        case 0:
        case 2:
          tmp_0 = false;
          break;
        case 1:
          // Inline function 'kotlin.let' call

          // Inline function 'kotlin.contracts.contract' call

          // Inline function 'kotlinx.serialization.json.internal.encodePolymorphically.<anonymous>' call

          var it = serializer.nl().sm();
          tmp_0 = equals(it, CLASS_getInstance()) || equals(it, OBJECT_getInstance());
          break;
        default:
          noWhenBranchMatchedException();
          break;
      }
      tmp = tmp_0;
    }
    var needDiscriminator = tmp;
    var baseClassDiscriminator = needDiscriminator ? classDiscriminator(serializer.nl(), this.t16()) : null;
    var tmp_1;
    if (isPolymorphicSerializer) {
      var casted = serializer instanceof AbstractPolymorphicSerializer ? serializer : THROW_CCE();
      $l$block_0: {
        // Inline function 'kotlin.requireNotNull' call
        // Inline function 'kotlin.contracts.contract' call
        if (value == null) {
          // Inline function 'kotlinx.serialization.json.internal.encodePolymorphically.<anonymous>' call
          var message = 'Value for serializer ' + toString(serializer.nl()) + ' should always be non-null. Please report issue to the kotlinx.serialization tracker.';
          throw IllegalArgumentException_init_$Create$(toString(message));
        } else {
          break $l$block_0;
        }
      }
      var actual = findPolymorphicSerializer_0(casted, this, value);
      if (!(baseClassDiscriminator == null)) {
        validateIfSealed$accessor$iffjvx(serializer, actual, baseClassDiscriminator);
      }
      checkKind(actual.nl().sm());
      tmp_1 = isInterface(actual, SerializationStrategy) ? actual : THROW_CCE();
    } else {
      tmp_1 = serializer;
    }
    var actualSerializer = tmp_1;
    if (!(baseClassDiscriminator == null)) {
      // Inline function 'kotlinx.serialization.json.internal.StreamingJsonEncoder.encodeSerializableValue.<anonymous>' call
      var serialName = actualSerializer.nl().rm();
      this.f1a_1 = baseClassDiscriminator;
      this.g1a_1 = serialName;
    }
    actualSerializer.ol(this, value);
  }
};
protoOf(StreamingJsonEncoder).ko = function (descriptor) {
  var newMode = switchMode(this.z19_1, descriptor);
  if (!(newMode.m1c_1 === _Char___init__impl__6a9atx(0))) {
    this.y19_1.h18(newMode.m1c_1);
    this.y19_1.c18();
  }
  var discriminator = this.f1a_1;
  if (!(discriminator == null)) {
    var tmp0_elvis_lhs = this.g1a_1;
    encodeTypeInfo(this, discriminator, tmp0_elvis_lhs == null ? descriptor.rm() : tmp0_elvis_lhs);
    this.f1a_1 = null;
    this.g1a_1 = null;
  }
  if (this.a1a_1.equals(newMode)) {
    return this;
  }
  var tmp1_safe_receiver = this.b1a_1;
  var tmp2_elvis_lhs = tmp1_safe_receiver == null ? null : tmp1_safe_receiver[newMode.p2_1];
  return tmp2_elvis_lhs == null ? new StreamingJsonEncoder(this.y19_1, this.z19_1, newMode, this.b1a_1) : tmp2_elvis_lhs;
};
protoOf(StreamingJsonEncoder).lo = function (descriptor) {
  if (!(this.a1a_1.n1c_1 === _Char___init__impl__6a9atx(0))) {
    this.y19_1.d18();
    this.y19_1.f18();
    this.y19_1.h18(this.a1a_1.n1c_1);
  }
};
protoOf(StreamingJsonEncoder).dp = function (descriptor, index) {
  switch (this.a1a_1.p2_1) {
    case 1:
      if (!this.y19_1.b18_1) {
        this.y19_1.h18(_Char___init__impl__6a9atx(44));
      }

      this.y19_1.e18();
      break;
    case 2:
      if (!this.y19_1.b18_1) {
        var tmp = this;
        var tmp_0;
        if ((index % 2 | 0) === 0) {
          this.y19_1.h18(_Char___init__impl__6a9atx(44));
          this.y19_1.e18();
          tmp_0 = true;
        } else {
          this.y19_1.h18(_Char___init__impl__6a9atx(58));
          this.y19_1.g18();
          tmp_0 = false;
        }
        tmp.e1a_1 = tmp_0;
      } else {
        this.e1a_1 = true;
        this.y19_1.e18();
      }

      break;
    case 3:
      if (index === 0)
        this.e1a_1 = true;
      if (index === 1) {
        this.y19_1.h18(_Char___init__impl__6a9atx(44));
        this.y19_1.g18();
        this.e1a_1 = false;
      }

      break;
    default:
      if (!this.y19_1.b18_1) {
        this.y19_1.h18(_Char___init__impl__6a9atx(44));
      }

      this.y19_1.e18();
      this.op(getJsonElementName(descriptor, this.z19_1, index));
      this.y19_1.h18(_Char___init__impl__6a9atx(58));
      this.y19_1.g18();
      break;
  }
  return true;
};
protoOf(StreamingJsonEncoder).cq = function (descriptor, index, serializer, value) {
  if (!(value == null) || this.d1a_1.h16_1) {
    protoOf(AbstractEncoder).cq.call(this, descriptor, index, serializer, value);
  }
};
protoOf(StreamingJsonEncoder).pp = function (descriptor) {
  var tmp;
  if (get_isUnsignedNumber(descriptor)) {
    // Inline function 'kotlinx.serialization.json.internal.StreamingJsonEncoder.composerAs' call
    var tmp_0;
    var tmp_1 = this.y19_1;
    if (tmp_1 instanceof ComposerForUnsignedNumbers) {
      tmp_0 = this.y19_1;
    } else {
      var p0 = this.y19_1.a18_1;
      var p1 = this.e1a_1;
      tmp_0 = new ComposerForUnsignedNumbers(p0, p1);
    }
    var tmp$ret$1 = tmp_0;
    tmp = new StreamingJsonEncoder(tmp$ret$1, this.z19_1, this.a1a_1, null);
  } else if (get_isUnquotedLiteral(descriptor)) {
    // Inline function 'kotlinx.serialization.json.internal.StreamingJsonEncoder.composerAs' call
    var tmp_2;
    var tmp_3 = this.y19_1;
    if (tmp_3 instanceof ComposerForUnquotedLiterals) {
      tmp_2 = this.y19_1;
    } else {
      var p0_0 = this.y19_1.a18_1;
      var p1_0 = this.e1a_1;
      tmp_2 = new ComposerForUnquotedLiterals(p0_0, p1_0);
    }
    var tmp$ret$3 = tmp_2;
    tmp = new StreamingJsonEncoder(tmp$ret$3, this.z19_1, this.a1a_1, null);
  } else if (!(this.f1a_1 == null)) {
    // Inline function 'kotlin.apply' call
    // Inline function 'kotlin.contracts.contract' call
    // Inline function 'kotlinx.serialization.json.internal.StreamingJsonEncoder.encodeInline.<anonymous>' call
    this.g1a_1 = descriptor.rm();
    tmp = this;
  } else {
    tmp = protoOf(AbstractEncoder).pp.call(this, descriptor);
  }
  return tmp;
};
protoOf(StreamingJsonEncoder).fp = function () {
  this.y19_1.j18('null');
};
protoOf(StreamingJsonEncoder).gp = function (value) {
  if (this.e1a_1) {
    this.op(value.toString());
  } else {
    this.y19_1.s18(value);
  }
};
protoOf(StreamingJsonEncoder).hp = function (value) {
  if (this.e1a_1) {
    this.op(value.toString());
  } else {
    this.y19_1.n18(value);
  }
};
protoOf(StreamingJsonEncoder).ip = function (value) {
  if (this.e1a_1) {
    this.op(value.toString());
  } else {
    this.y19_1.p18(value);
  }
};
protoOf(StreamingJsonEncoder).jp = function (value) {
  if (this.e1a_1) {
    this.op(value.toString());
  } else {
    this.y19_1.q18(value);
  }
};
protoOf(StreamingJsonEncoder).kp = function (value) {
  if (this.e1a_1) {
    this.op(value.toString());
  } else {
    this.y19_1.r18(value);
  }
};
protoOf(StreamingJsonEncoder).lp = function (value) {
  if (this.e1a_1) {
    this.op(value.toString());
  } else {
    this.y19_1.l18(value);
  }
  if (!this.d1a_1.m16_1 && !isFinite(value)) {
    throw InvalidFloatingPointEncoded(value, toString(this.y19_1.a18_1));
  }
};
protoOf(StreamingJsonEncoder).mp = function (value) {
  if (this.e1a_1) {
    this.op(value.toString());
  } else {
    this.y19_1.m18(value);
  }
  if (!this.d1a_1.m16_1 && !isFinite_0(value)) {
    throw InvalidFloatingPointEncoded(value, toString(this.y19_1.a18_1));
  }
};
protoOf(StreamingJsonEncoder).np = function (value) {
  this.op(toString_1(value));
};
protoOf(StreamingJsonEncoder).op = function (value) {
  return this.y19_1.t18(value);
};
function get_isUnsignedNumber(_this__u8e3s4) {
  _init_properties_StreamingJsonEncoder_kt__pn1bsi();
  return _this__u8e3s4.tm() && get_unsignedNumberDescriptors().u(_this__u8e3s4);
}
function get_isUnquotedLiteral(_this__u8e3s4) {
  _init_properties_StreamingJsonEncoder_kt__pn1bsi();
  return _this__u8e3s4.tm() && equals(_this__u8e3s4, get_jsonUnquotedLiteralDescriptor());
}
var properties_initialized_StreamingJsonEncoder_kt_6ifwwk;
function _init_properties_StreamingJsonEncoder_kt__pn1bsi() {
  if (!properties_initialized_StreamingJsonEncoder_kt_6ifwwk) {
    properties_initialized_StreamingJsonEncoder_kt_6ifwwk = true;
    unsignedNumberDescriptors = setOf([serializer_1(Companion_getInstance_0()).nl(), serializer_0(Companion_getInstance()).nl(), serializer_2(Companion_getInstance_1()).nl(), serializer_3(Companion_getInstance_2()).nl()]);
  }
}
function get_ESCAPE_STRINGS() {
  _init_properties_StringOps_kt__fcy1db();
  return ESCAPE_STRINGS;
}
var ESCAPE_STRINGS;
var ESCAPE_MARKERS;
function toHexChar(i) {
  _init_properties_StringOps_kt__fcy1db();
  var d = i & 15;
  var tmp;
  if (d < 10) {
    // Inline function 'kotlin.code' call
    var this_0 = _Char___init__impl__6a9atx(48);
    var tmp$ret$0 = Char__toInt_impl_vasixd(this_0);
    tmp = numberToChar(d + tmp$ret$0 | 0);
  } else {
    var tmp_0 = d - 10 | 0;
    // Inline function 'kotlin.code' call
    var this_1 = _Char___init__impl__6a9atx(97);
    var tmp$ret$1 = Char__toInt_impl_vasixd(this_1);
    tmp = numberToChar(tmp_0 + tmp$ret$1 | 0);
  }
  return tmp;
}
function printQuoted(_this__u8e3s4, value) {
  _init_properties_StringOps_kt__fcy1db();
  _this__u8e3s4.d8(_Char___init__impl__6a9atx(34));
  var lastPos = 0;
  var inductionVariable = 0;
  var last = charSequenceLength(value) - 1 | 0;
  if (inductionVariable <= last)
    do {
      var i = inductionVariable;
      inductionVariable = inductionVariable + 1 | 0;
      // Inline function 'kotlin.code' call
      var this_0 = charSequenceGet(value, i);
      var c = Char__toInt_impl_vasixd(this_0);
      if (c < get_ESCAPE_STRINGS().length && !(get_ESCAPE_STRINGS()[c] == null)) {
        _this__u8e3s4.ua(value, lastPos, i);
        _this__u8e3s4.c8(get_ESCAPE_STRINGS()[c]);
        lastPos = i + 1 | 0;
      }
    }
     while (inductionVariable <= last);
  if (!(lastPos === 0))
    _this__u8e3s4.ua(value, lastPos, value.length);
  else
    _this__u8e3s4.c8(value);
  _this__u8e3s4.d8(_Char___init__impl__6a9atx(34));
}
function toBooleanStrictOrNull_0(_this__u8e3s4) {
  _init_properties_StringOps_kt__fcy1db();
  return equals_0(_this__u8e3s4, 'true', true) ? true : equals_0(_this__u8e3s4, 'false', true) ? false : null;
}
var properties_initialized_StringOps_kt_wzaea7;
function _init_properties_StringOps_kt__fcy1db() {
  if (!properties_initialized_StringOps_kt_wzaea7) {
    properties_initialized_StringOps_kt_wzaea7 = true;
    // Inline function 'kotlin.apply' call
    // Inline function 'kotlin.arrayOfNulls' call
    var this_0 = fillArrayVal(Array(93), null);
    // Inline function 'kotlin.contracts.contract' call
    // Inline function 'kotlinx.serialization.json.internal.ESCAPE_STRINGS.<anonymous>' call
    var inductionVariable = 0;
    if (inductionVariable <= 31)
      do {
        var c = inductionVariable;
        inductionVariable = inductionVariable + 1 | 0;
        var c1 = toHexChar(c >> 12);
        var c2 = toHexChar(c >> 8);
        var c3 = toHexChar(c >> 4);
        var c4 = toHexChar(c);
        this_0[c] = '\\u' + toString_1(c1) + toString_1(c2) + toString_1(c3) + toString_1(c4);
      }
       while (inductionVariable <= 31);
    // Inline function 'kotlin.code' call
    var this_1 = _Char___init__impl__6a9atx(34);
    this_0[Char__toInt_impl_vasixd(this_1)] = '\\"';
    // Inline function 'kotlin.code' call
    var this_2 = _Char___init__impl__6a9atx(92);
    this_0[Char__toInt_impl_vasixd(this_2)] = '\\\\';
    // Inline function 'kotlin.code' call
    var this_3 = _Char___init__impl__6a9atx(9);
    this_0[Char__toInt_impl_vasixd(this_3)] = '\\t';
    // Inline function 'kotlin.code' call
    var this_4 = _Char___init__impl__6a9atx(8);
    this_0[Char__toInt_impl_vasixd(this_4)] = '\\b';
    // Inline function 'kotlin.code' call
    var this_5 = _Char___init__impl__6a9atx(10);
    this_0[Char__toInt_impl_vasixd(this_5)] = '\\n';
    // Inline function 'kotlin.code' call
    var this_6 = _Char___init__impl__6a9atx(13);
    this_0[Char__toInt_impl_vasixd(this_6)] = '\\r';
    this_0[12] = '\\f';
    ESCAPE_STRINGS = this_0;
    // Inline function 'kotlin.apply' call
    var this_7 = new Int8Array(93);
    // Inline function 'kotlin.contracts.contract' call
    // Inline function 'kotlinx.serialization.json.internal.ESCAPE_MARKERS.<anonymous>' call
    var inductionVariable_0 = 0;
    if (inductionVariable_0 <= 31)
      do {
        var c_0 = inductionVariable_0;
        inductionVariable_0 = inductionVariable_0 + 1 | 0;
        this_7[c_0] = 1;
      }
       while (inductionVariable_0 <= 31);
    // Inline function 'kotlin.code' call
    var this_8 = _Char___init__impl__6a9atx(34);
    this_7[Char__toInt_impl_vasixd(this_8)] = 34;
    // Inline function 'kotlin.code' call
    var this_9 = _Char___init__impl__6a9atx(92);
    this_7[Char__toInt_impl_vasixd(this_9)] = 92;
    // Inline function 'kotlin.code' call
    var this_10 = _Char___init__impl__6a9atx(9);
    this_7[Char__toInt_impl_vasixd(this_10)] = 116;
    // Inline function 'kotlin.code' call
    var this_11 = _Char___init__impl__6a9atx(8);
    this_7[Char__toInt_impl_vasixd(this_11)] = 98;
    // Inline function 'kotlin.code' call
    var this_12 = _Char___init__impl__6a9atx(10);
    this_7[Char__toInt_impl_vasixd(this_12)] = 110;
    // Inline function 'kotlin.code' call
    var this_13 = _Char___init__impl__6a9atx(13);
    this_7[Char__toInt_impl_vasixd(this_13)] = 114;
    this_7[12] = 102;
    ESCAPE_MARKERS = this_7;
  }
}
function unparsedPrimitive($this, literal, primitive, tag) {
  var type = startsWith(primitive, 'i') ? 'an ' + primitive : 'a ' + primitive;
  throw JsonDecodingException_0(-1, "Failed to parse literal '" + literal.toString() + "' as " + type + ' value at element: ' + $this.y1c(tag), toString($this.z1c()));
}
function AbstractJsonTreeDecoder(json, value, polymorphicDiscriminator) {
  polymorphicDiscriminator = polymorphicDiscriminator === VOID ? null : polymorphicDiscriminator;
  NamedValueDecoder.call(this);
  this.u1c_1 = json;
  this.v1c_1 = value;
  this.w1c_1 = polymorphicDiscriminator;
  this.x1c_1 = this.t16().o14_1;
}
protoOf(AbstractJsonTreeDecoder).t16 = function () {
  return this.u1c_1;
};
protoOf(AbstractJsonTreeDecoder).a2 = function () {
  return this.v1c_1;
};
protoOf(AbstractJsonTreeDecoder).zo = function () {
  return this.t16().zo();
};
protoOf(AbstractJsonTreeDecoder).z1c = function () {
  var tmp0_safe_receiver = this.w11();
  var tmp;
  if (tmp0_safe_receiver == null) {
    tmp = null;
  } else {
    // Inline function 'kotlin.let' call
    // Inline function 'kotlin.contracts.contract' call
    // Inline function 'kotlinx.serialization.json.internal.AbstractJsonTreeDecoder.currentObject.<anonymous>' call
    tmp = this.a1d(tmp0_safe_receiver);
  }
  var tmp1_elvis_lhs = tmp;
  return tmp1_elvis_lhs == null ? this.a2() : tmp1_elvis_lhs;
};
protoOf(AbstractJsonTreeDecoder).y1c = function (currentTag) {
  return this.y11() + ('.' + currentTag);
};
protoOf(AbstractJsonTreeDecoder).u16 = function () {
  return this.z1c();
};
protoOf(AbstractJsonTreeDecoder).jo = function (deserializer) {
  var tmp$ret$0;
  $l$block: {
    // Inline function 'kotlinx.serialization.json.internal.decodeSerializableValuePolymorphic' call
    var tmp;
    if (!(deserializer instanceof AbstractPolymorphicSerializer)) {
      tmp = true;
    } else {
      tmp = this.t16().o14_1.k16_1;
    }
    if (tmp) {
      tmp$ret$0 = deserializer.pl(this);
      break $l$block;
    }
    var discriminator = classDiscriminator(deserializer.nl(), this.t16());
    // Inline function 'kotlinx.serialization.json.internal.cast' call
    var value = this.u16();
    var serialName = deserializer.nl().rm();
    if (!(value instanceof JsonObject)) {
      var tmp_0 = getKClass(JsonObject).j9();
      var tmp_1 = getKClassFromExpression(value).j9();
      var tmp$ret$1 = this.y11();
      throw JsonDecodingException_0(-1, 'Expected ' + tmp_0 + ', but had ' + tmp_1 + ' as the serialized body of ' + serialName + ' at element: ' + tmp$ret$1, toString(value));
    }
    var jsonTree = value;
    var tmp0_safe_receiver = jsonTree.ic(discriminator);
    var tmp1_safe_receiver = tmp0_safe_receiver == null ? null : get_jsonPrimitive(tmp0_safe_receiver);
    var type = tmp1_safe_receiver == null ? null : get_contentOrNull(tmp1_safe_receiver);
    var tmp_2;
    try {
      tmp_2 = findPolymorphicSerializer(deserializer, this, type);
    } catch ($p) {
      var tmp_3;
      if ($p instanceof SerializationException) {
        var it = $p;
        throw JsonDecodingException_0(-1, ensureNotNull(it.message), jsonTree.toString());
      } else {
        throw $p;
      }
    }
    var tmp_4 = tmp_2;
    var actualSerializer = isInterface(tmp_4, DeserializationStrategy) ? tmp_4 : THROW_CCE();
    tmp$ret$0 = readPolymorphicJson(this.t16(), discriminator, jsonTree, actualSerializer);
  }
  return tmp$ret$0;
};
protoOf(AbstractJsonTreeDecoder).x11 = function (parentName, childName) {
  return childName;
};
protoOf(AbstractJsonTreeDecoder).ko = function (descriptor) {
  var currentObject = this.z1c();
  var tmp0_subject = descriptor.sm();
  var tmp;
  var tmp_0;
  if (equals(tmp0_subject, LIST_getInstance())) {
    tmp_0 = true;
  } else {
    tmp_0 = tmp0_subject instanceof PolymorphicKind;
  }
  if (tmp_0) {
    var tmp_1 = this.t16();
    // Inline function 'kotlinx.serialization.json.internal.AbstractJsonTreeDecoder.cast' call
    // Inline function 'kotlinx.serialization.json.internal.cast' call
    var serialName = descriptor.rm();
    if (!(currentObject instanceof JsonArray)) {
      var tmp_2 = getKClass(JsonArray).j9();
      var tmp_3 = getKClassFromExpression(currentObject).j9();
      // Inline function 'kotlinx.serialization.json.internal.AbstractJsonTreeDecoder.cast.<anonymous>' call
      var tmp$ret$0 = this.y11();
      throw JsonDecodingException_0(-1, 'Expected ' + tmp_2 + ', but had ' + tmp_3 + ' as the serialized body of ' + serialName + ' at element: ' + tmp$ret$0, toString(currentObject));
    }
    tmp = new JsonTreeListDecoder(tmp_1, currentObject);
  } else {
    if (equals(tmp0_subject, MAP_getInstance())) {
      // Inline function 'kotlinx.serialization.json.internal.selectMapMode' call
      var this_0 = this.t16();
      var keyDescriptor = carrierDescriptor(descriptor.zm(0), this_0.zo());
      var keyKind = keyDescriptor.sm();
      var tmp_4;
      var tmp_5;
      if (keyKind instanceof PrimitiveKind) {
        tmp_5 = true;
      } else {
        tmp_5 = equals(keyKind, ENUM_getInstance());
      }
      if (tmp_5) {
        // Inline function 'kotlinx.serialization.json.internal.AbstractJsonTreeDecoder.beginStructure.<anonymous>' call
        var tmp_6 = this.t16();
        // Inline function 'kotlinx.serialization.json.internal.AbstractJsonTreeDecoder.cast' call
        // Inline function 'kotlinx.serialization.json.internal.cast' call
        var serialName_0 = descriptor.rm();
        if (!(currentObject instanceof JsonObject)) {
          var tmp_7 = getKClass(JsonObject).j9();
          var tmp_8 = getKClassFromExpression(currentObject).j9();
          // Inline function 'kotlinx.serialization.json.internal.AbstractJsonTreeDecoder.cast.<anonymous>' call
          var tmp$ret$3 = this.y11();
          throw JsonDecodingException_0(-1, 'Expected ' + tmp_7 + ', but had ' + tmp_8 + ' as the serialized body of ' + serialName_0 + ' at element: ' + tmp$ret$3, toString(currentObject));
        }
        tmp_4 = new JsonTreeMapDecoder(tmp_6, currentObject);
      } else {
        if (this_0.o14_1.f16_1) {
          // Inline function 'kotlinx.serialization.json.internal.AbstractJsonTreeDecoder.beginStructure.<anonymous>' call
          var tmp_9 = this.t16();
          // Inline function 'kotlinx.serialization.json.internal.AbstractJsonTreeDecoder.cast' call
          // Inline function 'kotlinx.serialization.json.internal.cast' call
          var serialName_1 = descriptor.rm();
          if (!(currentObject instanceof JsonArray)) {
            var tmp_10 = getKClass(JsonArray).j9();
            var tmp_11 = getKClassFromExpression(currentObject).j9();
            // Inline function 'kotlinx.serialization.json.internal.AbstractJsonTreeDecoder.cast.<anonymous>' call
            var tmp$ret$7 = this.y11();
            throw JsonDecodingException_0(-1, 'Expected ' + tmp_10 + ', but had ' + tmp_11 + ' as the serialized body of ' + serialName_1 + ' at element: ' + tmp$ret$7, toString(currentObject));
          }
          tmp_4 = new JsonTreeListDecoder(tmp_9, currentObject);
        } else {
          throw InvalidKeyKindException(keyDescriptor);
        }
      }
      tmp = tmp_4;
    } else {
      var tmp_12 = this.t16();
      // Inline function 'kotlinx.serialization.json.internal.AbstractJsonTreeDecoder.cast' call
      // Inline function 'kotlinx.serialization.json.internal.cast' call
      var serialName_2 = descriptor.rm();
      if (!(currentObject instanceof JsonObject)) {
        var tmp_13 = getKClass(JsonObject).j9();
        var tmp_14 = getKClassFromExpression(currentObject).j9();
        // Inline function 'kotlinx.serialization.json.internal.AbstractJsonTreeDecoder.cast.<anonymous>' call
        var tmp$ret$12 = this.y11();
        throw JsonDecodingException_0(-1, 'Expected ' + tmp_13 + ', but had ' + tmp_14 + ' as the serialized body of ' + serialName_2 + ' at element: ' + tmp$ret$12, toString(currentObject));
      }
      tmp = new JsonTreeDecoder(tmp_12, currentObject, this.w1c_1);
    }
  }
  return tmp;
};
protoOf(AbstractJsonTreeDecoder).lo = function (descriptor) {
};
protoOf(AbstractJsonTreeDecoder).wn = function () {
  var tmp = this.z1c();
  return !(tmp instanceof JsonNull);
};
protoOf(AbstractJsonTreeDecoder).b1d = function (tag) {
  return !(this.a1d(tag) === JsonNull_getInstance());
};
protoOf(AbstractJsonTreeDecoder).a12 = function (tag) {
  return this.b1d((!(tag == null) ? typeof tag === 'string' : false) ? tag : THROW_CCE());
};
protoOf(AbstractJsonTreeDecoder).c1d = function (tag) {
  var tmp$ret$4;
  $l$block: {
    // Inline function 'kotlinx.serialization.json.internal.AbstractJsonTreeDecoder.getPrimitiveValue' call
    // Inline function 'kotlinx.serialization.json.internal.AbstractJsonTreeDecoder.cast' call
    // Inline function 'kotlinx.serialization.json.internal.cast' call
    var value = this.a1d(tag);
    if (!(value instanceof JsonPrimitive)) {
      var tmp = getKClass(JsonPrimitive).j9();
      var tmp_0 = getKClassFromExpression(value).j9();
      // Inline function 'kotlinx.serialization.json.internal.AbstractJsonTreeDecoder.cast.<anonymous>' call
      var tmp$ret$0 = this.y1c(tag);
      throw JsonDecodingException_0(-1, 'Expected ' + tmp + ', but had ' + tmp_0 + ' as the serialized body of ' + 'boolean' + ' at element: ' + tmp$ret$0, toString(value));
    }
    var literal = value;
    try {
      var tmp0_elvis_lhs = get_booleanOrNull(literal);
      var tmp_1;
      if (tmp0_elvis_lhs == null) {
        unparsedPrimitive(this, literal, 'boolean', tag);
      } else {
        tmp_1 = tmp0_elvis_lhs;
      }
      tmp$ret$4 = tmp_1;
      break $l$block;
    } catch ($p) {
      if ($p instanceof IllegalArgumentException) {
        var e = $p;
        unparsedPrimitive(this, literal, 'boolean', tag);
      } else {
        throw $p;
      }
    }
  }
  return tmp$ret$4;
};
protoOf(AbstractJsonTreeDecoder).b12 = function (tag) {
  return this.c1d((!(tag == null) ? typeof tag === 'string' : false) ? tag : THROW_CCE());
};
protoOf(AbstractJsonTreeDecoder).d1d = function (tag) {
  var tmp$ret$4;
  $l$block: {
    // Inline function 'kotlinx.serialization.json.internal.AbstractJsonTreeDecoder.getPrimitiveValue' call
    // Inline function 'kotlinx.serialization.json.internal.AbstractJsonTreeDecoder.cast' call
    // Inline function 'kotlinx.serialization.json.internal.cast' call
    var value = this.a1d(tag);
    if (!(value instanceof JsonPrimitive)) {
      var tmp = getKClass(JsonPrimitive).j9();
      var tmp_0 = getKClassFromExpression(value).j9();
      // Inline function 'kotlinx.serialization.json.internal.AbstractJsonTreeDecoder.cast.<anonymous>' call
      var tmp$ret$0 = this.y1c(tag);
      throw JsonDecodingException_0(-1, 'Expected ' + tmp + ', but had ' + tmp_0 + ' as the serialized body of ' + 'byte' + ' at element: ' + tmp$ret$0, toString(value));
    }
    var literal = value;
    try {
      // Inline function 'kotlinx.serialization.json.internal.AbstractJsonTreeDecoder.decodeTaggedByte.<anonymous>' call
      var result = get_int(literal);
      var tmp0_elvis_lhs = (-128 <= result ? result <= 127 : false) ? toByte(result) : null;
      var tmp_1;
      if (tmp0_elvis_lhs == null) {
        unparsedPrimitive(this, literal, 'byte', tag);
      } else {
        tmp_1 = tmp0_elvis_lhs;
      }
      tmp$ret$4 = tmp_1;
      break $l$block;
    } catch ($p) {
      if ($p instanceof IllegalArgumentException) {
        var e = $p;
        unparsedPrimitive(this, literal, 'byte', tag);
      } else {
        throw $p;
      }
    }
  }
  return tmp$ret$4;
};
protoOf(AbstractJsonTreeDecoder).c12 = function (tag) {
  return this.d1d((!(tag == null) ? typeof tag === 'string' : false) ? tag : THROW_CCE());
};
protoOf(AbstractJsonTreeDecoder).e1d = function (tag) {
  var tmp$ret$4;
  $l$block: {
    // Inline function 'kotlinx.serialization.json.internal.AbstractJsonTreeDecoder.getPrimitiveValue' call
    // Inline function 'kotlinx.serialization.json.internal.AbstractJsonTreeDecoder.cast' call
    // Inline function 'kotlinx.serialization.json.internal.cast' call
    var value = this.a1d(tag);
    if (!(value instanceof JsonPrimitive)) {
      var tmp = getKClass(JsonPrimitive).j9();
      var tmp_0 = getKClassFromExpression(value).j9();
      // Inline function 'kotlinx.serialization.json.internal.AbstractJsonTreeDecoder.cast.<anonymous>' call
      var tmp$ret$0 = this.y1c(tag);
      throw JsonDecodingException_0(-1, 'Expected ' + tmp + ', but had ' + tmp_0 + ' as the serialized body of ' + 'short' + ' at element: ' + tmp$ret$0, toString(value));
    }
    var literal = value;
    try {
      // Inline function 'kotlinx.serialization.json.internal.AbstractJsonTreeDecoder.decodeTaggedShort.<anonymous>' call
      var result = get_int(literal);
      var tmp0_elvis_lhs = (-32768 <= result ? result <= 32767 : false) ? toShort(result) : null;
      var tmp_1;
      if (tmp0_elvis_lhs == null) {
        unparsedPrimitive(this, literal, 'short', tag);
      } else {
        tmp_1 = tmp0_elvis_lhs;
      }
      tmp$ret$4 = tmp_1;
      break $l$block;
    } catch ($p) {
      if ($p instanceof IllegalArgumentException) {
        var e = $p;
        unparsedPrimitive(this, literal, 'short', tag);
      } else {
        throw $p;
      }
    }
  }
  return tmp$ret$4;
};
protoOf(AbstractJsonTreeDecoder).d12 = function (tag) {
  return this.e1d((!(tag == null) ? typeof tag === 'string' : false) ? tag : THROW_CCE());
};
protoOf(AbstractJsonTreeDecoder).f1d = function (tag) {
  var tmp$ret$4;
  $l$block: {
    // Inline function 'kotlinx.serialization.json.internal.AbstractJsonTreeDecoder.getPrimitiveValue' call
    // Inline function 'kotlinx.serialization.json.internal.AbstractJsonTreeDecoder.cast' call
    // Inline function 'kotlinx.serialization.json.internal.cast' call
    var value = this.a1d(tag);
    if (!(value instanceof JsonPrimitive)) {
      var tmp = getKClass(JsonPrimitive).j9();
      var tmp_0 = getKClassFromExpression(value).j9();
      // Inline function 'kotlinx.serialization.json.internal.AbstractJsonTreeDecoder.cast.<anonymous>' call
      var tmp$ret$0 = this.y1c(tag);
      throw JsonDecodingException_0(-1, 'Expected ' + tmp + ', but had ' + tmp_0 + ' as the serialized body of ' + 'int' + ' at element: ' + tmp$ret$0, toString(value));
    }
    var literal = value;
    try {
      // Inline function 'kotlinx.serialization.json.internal.AbstractJsonTreeDecoder.decodeTaggedInt.<anonymous>' call
      var tmp0_elvis_lhs = get_int(literal);
      var tmp_1;
      if (tmp0_elvis_lhs == null) {
        unparsedPrimitive(this, literal, 'int', tag);
      } else {
        tmp_1 = tmp0_elvis_lhs;
      }
      tmp$ret$4 = tmp_1;
      break $l$block;
    } catch ($p) {
      if ($p instanceof IllegalArgumentException) {
        var e = $p;
        unparsedPrimitive(this, literal, 'int', tag);
      } else {
        throw $p;
      }
    }
  }
  return tmp$ret$4;
};
protoOf(AbstractJsonTreeDecoder).e12 = function (tag) {
  return this.f1d((!(tag == null) ? typeof tag === 'string' : false) ? tag : THROW_CCE());
};
protoOf(AbstractJsonTreeDecoder).g1d = function (tag) {
  var tmp$ret$4;
  $l$block: {
    // Inline function 'kotlinx.serialization.json.internal.AbstractJsonTreeDecoder.getPrimitiveValue' call
    // Inline function 'kotlinx.serialization.json.internal.AbstractJsonTreeDecoder.cast' call
    // Inline function 'kotlinx.serialization.json.internal.cast' call
    var value = this.a1d(tag);
    if (!(value instanceof JsonPrimitive)) {
      var tmp = getKClass(JsonPrimitive).j9();
      var tmp_0 = getKClassFromExpression(value).j9();
      // Inline function 'kotlinx.serialization.json.internal.AbstractJsonTreeDecoder.cast.<anonymous>' call
      var tmp$ret$0 = this.y1c(tag);
      throw JsonDecodingException_0(-1, 'Expected ' + tmp + ', but had ' + tmp_0 + ' as the serialized body of ' + 'long' + ' at element: ' + tmp$ret$0, toString(value));
    }
    var literal = value;
    try {
      // Inline function 'kotlinx.serialization.json.internal.AbstractJsonTreeDecoder.decodeTaggedLong.<anonymous>' call
      var tmp0_elvis_lhs = get_long(literal);
      var tmp_1;
      if (tmp0_elvis_lhs == null) {
        unparsedPrimitive(this, literal, 'long', tag);
      } else {
        tmp_1 = tmp0_elvis_lhs;
      }
      tmp$ret$4 = tmp_1;
      break $l$block;
    } catch ($p) {
      if ($p instanceof IllegalArgumentException) {
        var e = $p;
        unparsedPrimitive(this, literal, 'long', tag);
      } else {
        throw $p;
      }
    }
  }
  return tmp$ret$4;
};
protoOf(AbstractJsonTreeDecoder).f12 = function (tag) {
  return this.g1d((!(tag == null) ? typeof tag === 'string' : false) ? tag : THROW_CCE());
};
protoOf(AbstractJsonTreeDecoder).h1d = function (tag) {
  var tmp$ret$4;
  $l$block: {
    // Inline function 'kotlinx.serialization.json.internal.AbstractJsonTreeDecoder.getPrimitiveValue' call
    // Inline function 'kotlinx.serialization.json.internal.AbstractJsonTreeDecoder.cast' call
    // Inline function 'kotlinx.serialization.json.internal.cast' call
    var value = this.a1d(tag);
    if (!(value instanceof JsonPrimitive)) {
      var tmp = getKClass(JsonPrimitive).j9();
      var tmp_0 = getKClassFromExpression(value).j9();
      // Inline function 'kotlinx.serialization.json.internal.AbstractJsonTreeDecoder.cast.<anonymous>' call
      var tmp$ret$0 = this.y1c(tag);
      throw JsonDecodingException_0(-1, 'Expected ' + tmp + ', but had ' + tmp_0 + ' as the serialized body of ' + 'float' + ' at element: ' + tmp$ret$0, toString(value));
    }
    var literal = value;
    try {
      // Inline function 'kotlinx.serialization.json.internal.AbstractJsonTreeDecoder.decodeTaggedFloat.<anonymous>' call
      var tmp0_elvis_lhs = get_float(literal);
      var tmp_1;
      if (tmp0_elvis_lhs == null) {
        unparsedPrimitive(this, literal, 'float', tag);
      } else {
        tmp_1 = tmp0_elvis_lhs;
      }
      tmp$ret$4 = tmp_1;
      break $l$block;
    } catch ($p) {
      if ($p instanceof IllegalArgumentException) {
        var e = $p;
        unparsedPrimitive(this, literal, 'float', tag);
      } else {
        throw $p;
      }
    }
  }
  var result = tmp$ret$4;
  var specialFp = this.t16().o14_1.m16_1;
  if (specialFp || isFinite(result))
    return result;
  throw InvalidFloatingPointDecoded(result, tag, toString(this.z1c()));
};
protoOf(AbstractJsonTreeDecoder).g12 = function (tag) {
  return this.h1d((!(tag == null) ? typeof tag === 'string' : false) ? tag : THROW_CCE());
};
protoOf(AbstractJsonTreeDecoder).i1d = function (tag) {
  var tmp$ret$4;
  $l$block: {
    // Inline function 'kotlinx.serialization.json.internal.AbstractJsonTreeDecoder.getPrimitiveValue' call
    // Inline function 'kotlinx.serialization.json.internal.AbstractJsonTreeDecoder.cast' call
    // Inline function 'kotlinx.serialization.json.internal.cast' call
    var value = this.a1d(tag);
    if (!(value instanceof JsonPrimitive)) {
      var tmp = getKClass(JsonPrimitive).j9();
      var tmp_0 = getKClassFromExpression(value).j9();
      // Inline function 'kotlinx.serialization.json.internal.AbstractJsonTreeDecoder.cast.<anonymous>' call
      var tmp$ret$0 = this.y1c(tag);
      throw JsonDecodingException_0(-1, 'Expected ' + tmp + ', but had ' + tmp_0 + ' as the serialized body of ' + 'double' + ' at element: ' + tmp$ret$0, toString(value));
    }
    var literal = value;
    try {
      // Inline function 'kotlinx.serialization.json.internal.AbstractJsonTreeDecoder.decodeTaggedDouble.<anonymous>' call
      var tmp0_elvis_lhs = get_double(literal);
      var tmp_1;
      if (tmp0_elvis_lhs == null) {
        unparsedPrimitive(this, literal, 'double', tag);
      } else {
        tmp_1 = tmp0_elvis_lhs;
      }
      tmp$ret$4 = tmp_1;
      break $l$block;
    } catch ($p) {
      if ($p instanceof IllegalArgumentException) {
        var e = $p;
        unparsedPrimitive(this, literal, 'double', tag);
      } else {
        throw $p;
      }
    }
  }
  var result = tmp$ret$4;
  var specialFp = this.t16().o14_1.m16_1;
  if (specialFp || isFinite_0(result))
    return result;
  throw InvalidFloatingPointDecoded(result, tag, toString(this.z1c()));
};
protoOf(AbstractJsonTreeDecoder).h12 = function (tag) {
  return this.i1d((!(tag == null) ? typeof tag === 'string' : false) ? tag : THROW_CCE());
};
protoOf(AbstractJsonTreeDecoder).j1d = function (tag) {
  var tmp$ret$4;
  $l$block: {
    // Inline function 'kotlinx.serialization.json.internal.AbstractJsonTreeDecoder.getPrimitiveValue' call
    // Inline function 'kotlinx.serialization.json.internal.AbstractJsonTreeDecoder.cast' call
    // Inline function 'kotlinx.serialization.json.internal.cast' call
    var value = this.a1d(tag);
    if (!(value instanceof JsonPrimitive)) {
      var tmp = getKClass(JsonPrimitive).j9();
      var tmp_0 = getKClassFromExpression(value).j9();
      // Inline function 'kotlinx.serialization.json.internal.AbstractJsonTreeDecoder.cast.<anonymous>' call
      var tmp$ret$0 = this.y1c(tag);
      throw JsonDecodingException_0(-1, 'Expected ' + tmp + ', but had ' + tmp_0 + ' as the serialized body of ' + 'char' + ' at element: ' + tmp$ret$0, toString(value));
    }
    var literal = value;
    try {
      // Inline function 'kotlinx.serialization.json.internal.AbstractJsonTreeDecoder.decodeTaggedChar.<anonymous>' call
      var tmp0_elvis_lhs = new Char(single(literal.c17()));
      var tmp_1;
      if (tmp0_elvis_lhs == null) {
        unparsedPrimitive(this, literal, 'char', tag);
      } else {
        tmp_1 = tmp0_elvis_lhs;
      }
      tmp$ret$4 = tmp_1.l1_1;
      break $l$block;
    } catch ($p) {
      if ($p instanceof IllegalArgumentException) {
        var e = $p;
        unparsedPrimitive(this, literal, 'char', tag);
      } else {
        throw $p;
      }
    }
  }
  return tmp$ret$4;
};
protoOf(AbstractJsonTreeDecoder).i12 = function (tag) {
  return this.j1d((!(tag == null) ? typeof tag === 'string' : false) ? tag : THROW_CCE());
};
protoOf(AbstractJsonTreeDecoder).k1d = function (tag) {
  // Inline function 'kotlinx.serialization.json.internal.AbstractJsonTreeDecoder.cast' call
  // Inline function 'kotlinx.serialization.json.internal.cast' call
  var value = this.a1d(tag);
  if (!(value instanceof JsonPrimitive)) {
    var tmp = getKClass(JsonPrimitive).j9();
    var tmp_0 = getKClassFromExpression(value).j9();
    // Inline function 'kotlinx.serialization.json.internal.AbstractJsonTreeDecoder.cast.<anonymous>' call
    var tmp$ret$0 = this.y1c(tag);
    throw JsonDecodingException_0(-1, 'Expected ' + tmp + ', but had ' + tmp_0 + ' as the serialized body of ' + 'string' + ' at element: ' + tmp$ret$0, toString(value));
  }
  var value_0 = value;
  if (!(value_0 instanceof JsonLiteral))
    throw JsonDecodingException_0(-1, "Expected string value for a non-null key '" + tag + "', got null literal instead at element: " + this.y1c(tag), toString(this.z1c()));
  if (!value_0.f17_1 && !this.t16().o14_1.e16_1) {
    throw JsonDecodingException_0(-1, "String literal for key '" + tag + "' should be quoted at element: " + this.y1c(tag) + ".\nUse 'isLenient = true' in 'Json {}' builder to accept non-compliant JSON.", toString(this.z1c()));
  }
  return value_0.h17_1;
};
protoOf(AbstractJsonTreeDecoder).j12 = function (tag) {
  return this.k1d((!(tag == null) ? typeof tag === 'string' : false) ? tag : THROW_CCE());
};
protoOf(AbstractJsonTreeDecoder).l1d = function (tag, inlineDescriptor) {
  var tmp;
  if (get_isUnsignedNumber(inlineDescriptor)) {
    var tmp_0 = this.t16();
    // Inline function 'kotlinx.serialization.json.internal.AbstractJsonTreeDecoder.getPrimitiveValue' call
    // Inline function 'kotlinx.serialization.json.internal.AbstractJsonTreeDecoder.cast' call
    var value = this.a1d(tag);
    // Inline function 'kotlinx.serialization.json.internal.cast' call
    var serialName = inlineDescriptor.rm();
    if (!(value instanceof JsonPrimitive)) {
      var tmp_1 = getKClass(JsonPrimitive).j9();
      var tmp_2 = getKClassFromExpression(value).j9();
      // Inline function 'kotlinx.serialization.json.internal.AbstractJsonTreeDecoder.cast.<anonymous>' call
      var tmp$ret$0 = this.y1c(tag);
      throw JsonDecodingException_0(-1, 'Expected ' + tmp_1 + ', but had ' + tmp_2 + ' as the serialized body of ' + serialName + ' at element: ' + tmp$ret$0, toString(value));
    }
    var lexer = StringJsonLexer_0(tmp_0, value.c17());
    tmp = new JsonDecoderForUnsignedTypes(lexer, this.t16());
  } else {
    tmp = protoOf(NamedValueDecoder).k12.call(this, tag, inlineDescriptor);
  }
  return tmp;
};
protoOf(AbstractJsonTreeDecoder).k12 = function (tag, inlineDescriptor) {
  return this.l1d((!(tag == null) ? typeof tag === 'string' : false) ? tag : THROW_CCE(), inlineDescriptor);
};
protoOf(AbstractJsonTreeDecoder).ho = function (descriptor) {
  return !(this.w11() == null) ? protoOf(NamedValueDecoder).ho.call(this, descriptor) : (new JsonPrimitiveDecoder(this.t16(), this.a2(), this.w1c_1)).ho(descriptor);
};
function coerceInputValue_0($this, descriptor, index, tag) {
  var tmp$ret$1;
  $l$block_2: {
    // Inline function 'kotlinx.serialization.json.internal.tryCoerceValue' call
    var this_0 = $this.t16();
    var isOptional = descriptor.an(index);
    var elementDescriptor = descriptor.zm(index);
    var tmp;
    if (isOptional && !elementDescriptor.nm()) {
      // Inline function 'kotlinx.serialization.json.internal.JsonTreeDecoder.coerceInputValue.<anonymous>' call
      var tmp_0 = $this.a1d(tag);
      tmp = tmp_0 instanceof JsonNull;
    } else {
      tmp = false;
    }
    if (tmp) {
      tmp$ret$1 = true;
      break $l$block_2;
    }
    if (equals(elementDescriptor.sm(), ENUM_getInstance())) {
      var tmp_1;
      if (elementDescriptor.nm()) {
        // Inline function 'kotlinx.serialization.json.internal.JsonTreeDecoder.coerceInputValue.<anonymous>' call
        var tmp_2 = $this.a1d(tag);
        tmp_1 = tmp_2 instanceof JsonNull;
      } else {
        tmp_1 = false;
      }
      if (tmp_1) {
        tmp$ret$1 = false;
        break $l$block_2;
      }
      // Inline function 'kotlinx.serialization.json.internal.JsonTreeDecoder.coerceInputValue.<anonymous>' call
      var tmp_3 = $this.a1d(tag);
      var tmp0_safe_receiver = tmp_3 instanceof JsonPrimitive ? tmp_3 : null;
      var tmp0_elvis_lhs = tmp0_safe_receiver == null ? null : get_contentOrNull(tmp0_safe_receiver);
      var tmp_4;
      if (tmp0_elvis_lhs == null) {
        tmp$ret$1 = false;
        break $l$block_2;
      } else {
        tmp_4 = tmp0_elvis_lhs;
      }
      var enumValue = tmp_4;
      var enumIndex = getJsonNameIndex(elementDescriptor, this_0, enumValue);
      var coerceToNull = !this_0.o14_1.h16_1 && elementDescriptor.nm();
      if (enumIndex === -3 && (isOptional || coerceToNull)) {
        // Inline function 'kotlinx.serialization.json.internal.tryCoerceValue.<anonymous>' call
        tmp$ret$1 = true;
        break $l$block_2;
      }
    }
    tmp$ret$1 = false;
  }
  return tmp$ret$1;
}
function absenceIsNull($this, descriptor, index) {
  $this.v1d_1 = (!$this.t16().o14_1.h16_1 && !descriptor.an(index) && descriptor.zm(index).nm());
  return $this.v1d_1;
}
function JsonTreeDecoder(json, value, polymorphicDiscriminator, polyDescriptor) {
  polymorphicDiscriminator = polymorphicDiscriminator === VOID ? null : polymorphicDiscriminator;
  polyDescriptor = polyDescriptor === VOID ? null : polyDescriptor;
  AbstractJsonTreeDecoder.call(this, json, value, polymorphicDiscriminator);
  this.s1d_1 = value;
  this.t1d_1 = polyDescriptor;
  this.u1d_1 = 0;
  this.v1d_1 = false;
}
protoOf(JsonTreeDecoder).a2 = function () {
  return this.s1d_1;
};
protoOf(JsonTreeDecoder).bp = function (descriptor) {
  while (this.u1d_1 < descriptor.um()) {
    var _unary__edvuaz = this.u1d_1;
    this.u1d_1 = _unary__edvuaz + 1 | 0;
    var name = this.r11(descriptor, _unary__edvuaz);
    var index = this.u1d_1 - 1 | 0;
    this.v1d_1 = false;
    var tmp;
    var tmp_0;
    // Inline function 'kotlin.collections.contains' call
    // Inline function 'kotlin.collections.containsKey' call
    var this_0 = this.a2();
    if ((isInterface(this_0, KtMap) ? this_0 : THROW_CCE()).b2(name)) {
      tmp_0 = true;
    } else {
      tmp_0 = absenceIsNull(this, descriptor, index);
    }
    if (tmp_0) {
      tmp = !this.x1c_1.j16_1 || !coerceInputValue_0(this, descriptor, index, name);
    } else {
      tmp = false;
    }
    if (tmp) {
      return index;
    }
  }
  return -1;
};
protoOf(JsonTreeDecoder).wn = function () {
  return !this.v1d_1 && protoOf(AbstractJsonTreeDecoder).wn.call(this);
};
protoOf(JsonTreeDecoder).s11 = function (descriptor, index) {
  var strategy = namingStrategy(descriptor, this.t16());
  var baseName = descriptor.wm(index);
  if (strategy == null) {
    if (!this.x1c_1.n16_1)
      return baseName;
    if (this.a2().e2().u(baseName))
      return baseName;
  }
  var deserializationNamesMap_0 = deserializationNamesMap(this.t16(), descriptor);
  // Inline function 'kotlin.collections.find' call
  var this_0 = this.a2().e2();
  var tmp$ret$1;
  $l$block: {
    // Inline function 'kotlin.collections.firstOrNull' call
    var tmp0_iterator = this_0.m();
    while (tmp0_iterator.n()) {
      var element = tmp0_iterator.o();
      // Inline function 'kotlinx.serialization.json.internal.JsonTreeDecoder.elementName.<anonymous>' call
      if (deserializationNamesMap_0.d2(element) === index) {
        tmp$ret$1 = element;
        break $l$block;
      }
    }
    tmp$ret$1 = null;
  }
  var tmp0_safe_receiver = tmp$ret$1;
  if (tmp0_safe_receiver == null)
    null;
  else {
    // Inline function 'kotlin.let' call
    // Inline function 'kotlin.contracts.contract' call
    return tmp0_safe_receiver;
  }
  var fallbackName = strategy == null ? null : strategy.o19(descriptor, index, baseName);
  return fallbackName == null ? baseName : fallbackName;
};
protoOf(JsonTreeDecoder).a1d = function (tag) {
  return getValue(this.a2(), tag);
};
protoOf(JsonTreeDecoder).ko = function (descriptor) {
  if (descriptor === this.t1d_1) {
    var tmp = this.t16();
    // Inline function 'kotlinx.serialization.json.internal.AbstractJsonTreeDecoder.cast' call
    var value = this.z1c();
    // Inline function 'kotlinx.serialization.json.internal.cast' call
    var serialName = this.t1d_1.rm();
    if (!(value instanceof JsonObject)) {
      var tmp_0 = getKClass(JsonObject).j9();
      var tmp_1 = getKClassFromExpression(value).j9();
      // Inline function 'kotlinx.serialization.json.internal.AbstractJsonTreeDecoder.cast.<anonymous>' call
      var tmp$ret$0 = this.y11();
      throw JsonDecodingException_0(-1, 'Expected ' + tmp_0 + ', but had ' + tmp_1 + ' as the serialized body of ' + serialName + ' at element: ' + tmp$ret$0, toString(value));
    }
    return new JsonTreeDecoder(tmp, value, this.w1c_1, this.t1d_1);
  }
  return protoOf(AbstractJsonTreeDecoder).ko.call(this, descriptor);
};
protoOf(JsonTreeDecoder).lo = function (descriptor) {
  var tmp;
  if (this.x1c_1.d16_1) {
    tmp = true;
  } else {
    var tmp_0 = descriptor.sm();
    tmp = tmp_0 instanceof PolymorphicKind;
  }
  if (tmp)
    return Unit_instance;
  var strategy = namingStrategy(descriptor, this.t16());
  var tmp_1;
  if (strategy == null && !this.x1c_1.n16_1) {
    tmp_1 = jsonCachedSerialNames(descriptor);
  } else if (!(strategy == null)) {
    tmp_1 = deserializationNamesMap(this.t16(), descriptor).e2();
  } else {
    var tmp_2 = jsonCachedSerialNames(descriptor);
    // Inline function 'kotlin.collections.orEmpty' call
    var tmp0_safe_receiver = get_schemaCache(this.t16()).z1b(descriptor, get_JsonDeserializationNamesKey());
    var tmp0_elvis_lhs = tmp0_safe_receiver == null ? null : tmp0_safe_receiver.e2();
    var tmp$ret$0 = tmp0_elvis_lhs == null ? emptySet() : tmp0_elvis_lhs;
    tmp_1 = plus_0(tmp_2, tmp$ret$0);
  }
  var names = tmp_1;
  var _iterator__ex2g4s = this.a2().e2().m();
  while (_iterator__ex2g4s.n()) {
    var key = _iterator__ex2g4s.o();
    if (!names.u(key) && !(key === this.w1c_1)) {
      throw UnknownKeyException(key, this.a2().toString());
    }
  }
};
function JsonTreeListDecoder(json, value) {
  AbstractJsonTreeDecoder.call(this, json, value);
  this.c1e_1 = value;
  this.d1e_1 = this.c1e_1.p();
  this.e1e_1 = -1;
}
protoOf(JsonTreeListDecoder).a2 = function () {
  return this.c1e_1;
};
protoOf(JsonTreeListDecoder).s11 = function (descriptor, index) {
  return index.toString();
};
protoOf(JsonTreeListDecoder).a1d = function (tag) {
  return this.c1e_1.q(toInt(tag));
};
protoOf(JsonTreeListDecoder).bp = function (descriptor) {
  while (this.e1e_1 < (this.d1e_1 - 1 | 0)) {
    this.e1e_1 = this.e1e_1 + 1 | 0;
    return this.e1e_1;
  }
  return -1;
};
function JsonPrimitiveDecoder(json, value, polymorphicDiscriminator) {
  polymorphicDiscriminator = polymorphicDiscriminator === VOID ? null : polymorphicDiscriminator;
  AbstractJsonTreeDecoder.call(this, json, value, polymorphicDiscriminator);
  this.l1e_1 = value;
  this.l12('primitive');
}
protoOf(JsonPrimitiveDecoder).a2 = function () {
  return this.l1e_1;
};
protoOf(JsonPrimitiveDecoder).bp = function (descriptor) {
  return 0;
};
protoOf(JsonPrimitiveDecoder).a1d = function (tag) {
  // Inline function 'kotlin.require' call
  // Inline function 'kotlin.contracts.contract' call
  if (!(tag === 'primitive')) {
    // Inline function 'kotlinx.serialization.json.internal.JsonPrimitiveDecoder.currentElement.<anonymous>' call
    var message = "This input can only handle primitives with 'primitive' tag";
    throw IllegalArgumentException_init_$Create$(toString(message));
  }
  return this.l1e_1;
};
function JsonTreeMapDecoder(json, value) {
  JsonTreeDecoder.call(this, json, value);
  this.w1e_1 = value;
  this.x1e_1 = toList(this.w1e_1.e2());
  this.y1e_1 = imul(this.x1e_1.p(), 2);
  this.z1e_1 = -1;
}
protoOf(JsonTreeMapDecoder).a2 = function () {
  return this.w1e_1;
};
protoOf(JsonTreeMapDecoder).s11 = function (descriptor, index) {
  var i = index / 2 | 0;
  return this.x1e_1.q(i);
};
protoOf(JsonTreeMapDecoder).bp = function (descriptor) {
  while (this.z1e_1 < (this.y1e_1 - 1 | 0)) {
    this.z1e_1 = this.z1e_1 + 1 | 0;
    return this.z1e_1;
  }
  return -1;
};
protoOf(JsonTreeMapDecoder).a1d = function (tag) {
  return (this.z1e_1 % 2 | 0) === 0 ? JsonPrimitive_0(tag) : getValue(this.w1e_1, tag);
};
protoOf(JsonTreeMapDecoder).lo = function (descriptor) {
};
function readPolymorphicJson(_this__u8e3s4, discriminator, element, deserializer) {
  return (new JsonTreeDecoder(_this__u8e3s4, element, discriminator, deserializer.nl())).jo(deserializer);
}
var WriteMode_OBJ_instance;
var WriteMode_LIST_instance;
var WriteMode_MAP_instance;
var WriteMode_POLY_OBJ_instance;
function values() {
  return [WriteMode_OBJ_getInstance(), WriteMode_LIST_getInstance(), WriteMode_MAP_getInstance(), WriteMode_POLY_OBJ_getInstance()];
}
function get_entries() {
  if ($ENTRIES == null)
    $ENTRIES = enumEntries(values());
  return $ENTRIES;
}
var WriteMode_entriesInitialized;
function WriteMode_initEntries() {
  if (WriteMode_entriesInitialized)
    return Unit_instance;
  WriteMode_entriesInitialized = true;
  WriteMode_OBJ_instance = new WriteMode('OBJ', 0, _Char___init__impl__6a9atx(123), _Char___init__impl__6a9atx(125));
  WriteMode_LIST_instance = new WriteMode('LIST', 1, _Char___init__impl__6a9atx(91), _Char___init__impl__6a9atx(93));
  WriteMode_MAP_instance = new WriteMode('MAP', 2, _Char___init__impl__6a9atx(123), _Char___init__impl__6a9atx(125));
  WriteMode_POLY_OBJ_instance = new WriteMode('POLY_OBJ', 3, _Char___init__impl__6a9atx(91), _Char___init__impl__6a9atx(93));
}
var $ENTRIES;
function WriteMode(name, ordinal, begin, end) {
  Enum.call(this, name, ordinal);
  this.m1c_1 = begin;
  this.n1c_1 = end;
}
function switchMode(_this__u8e3s4, desc) {
  var tmp0_subject = desc.sm();
  var tmp;
  if (tmp0_subject instanceof PolymorphicKind) {
    tmp = WriteMode_POLY_OBJ_getInstance();
  } else {
    if (equals(tmp0_subject, LIST_getInstance())) {
      tmp = WriteMode_LIST_getInstance();
    } else {
      if (equals(tmp0_subject, MAP_getInstance())) {
        // Inline function 'kotlinx.serialization.json.internal.selectMapMode' call
        var keyDescriptor = carrierDescriptor(desc.zm(0), _this__u8e3s4.zo());
        var keyKind = keyDescriptor.sm();
        var tmp_0;
        var tmp_1;
        if (keyKind instanceof PrimitiveKind) {
          tmp_1 = true;
        } else {
          tmp_1 = equals(keyKind, ENUM_getInstance());
        }
        if (tmp_1) {
          // Inline function 'kotlinx.serialization.json.internal.switchMode.<anonymous>' call
          tmp_0 = WriteMode_MAP_getInstance();
        } else {
          if (_this__u8e3s4.o14_1.f16_1) {
            // Inline function 'kotlinx.serialization.json.internal.switchMode.<anonymous>' call
            tmp_0 = WriteMode_LIST_getInstance();
          } else {
            throw InvalidKeyKindException(keyDescriptor);
          }
        }
        tmp = tmp_0;
      } else {
        tmp = WriteMode_OBJ_getInstance();
      }
    }
  }
  return tmp;
}
function carrierDescriptor(_this__u8e3s4, module_0) {
  var tmp;
  if (equals(_this__u8e3s4.sm(), CONTEXTUAL_getInstance())) {
    var tmp0_safe_receiver = getContextualDescriptor(module_0, _this__u8e3s4);
    var tmp1_elvis_lhs = tmp0_safe_receiver == null ? null : carrierDescriptor(tmp0_safe_receiver, module_0);
    tmp = tmp1_elvis_lhs == null ? _this__u8e3s4 : tmp1_elvis_lhs;
  } else if (_this__u8e3s4.tm()) {
    tmp = carrierDescriptor(_this__u8e3s4.zm(0), module_0);
  } else {
    tmp = _this__u8e3s4;
  }
  return tmp;
}
function WriteMode_OBJ_getInstance() {
  WriteMode_initEntries();
  return WriteMode_OBJ_instance;
}
function WriteMode_LIST_getInstance() {
  WriteMode_initEntries();
  return WriteMode_LIST_instance;
}
function WriteMode_MAP_getInstance() {
  WriteMode_initEntries();
  return WriteMode_MAP_instance;
}
function WriteMode_POLY_OBJ_getInstance() {
  WriteMode_initEntries();
  return WriteMode_POLY_OBJ_instance;
}
function appendEscape($this, lastPosition, current) {
  $this.a1f(lastPosition, current);
  return appendEsc($this, current + 1 | 0);
}
function decodedString($this, lastPosition, currentPosition) {
  $this.a1f(lastPosition, currentPosition);
  var result = $this.h15_1.toString();
  $this.h15_1.ab(0);
  return result;
}
function takePeeked($this) {
  // Inline function 'kotlin.also' call
  var this_0 = ensureNotNull($this.g15_1);
  // Inline function 'kotlin.contracts.contract' call
  // Inline function 'kotlinx.serialization.json.internal.AbstractJsonLexer.takePeeked.<anonymous>' call
  $this.g15_1 = null;
  return this_0;
}
function wasUnquotedString($this) {
  return !(charSequenceGet($this.b1f(), $this.e15_1 - 1 | 0) === _Char___init__impl__6a9atx(34));
}
function appendEsc($this, startPosition) {
  var currentPosition = startPosition;
  currentPosition = $this.c1f(currentPosition);
  if (currentPosition === -1) {
    $this.k19('Expected escape sequence to continue, got EOF');
  }
  var tmp = $this.b1f();
  var _unary__edvuaz = currentPosition;
  currentPosition = _unary__edvuaz + 1 | 0;
  var currentChar = charSequenceGet(tmp, _unary__edvuaz);
  if (currentChar === _Char___init__impl__6a9atx(117)) {
    return appendHex($this, $this.b1f(), currentPosition);
  }
  // Inline function 'kotlin.code' call
  var tmp$ret$0 = Char__toInt_impl_vasixd(currentChar);
  var c = escapeToChar(tmp$ret$0);
  if (c === _Char___init__impl__6a9atx(0)) {
    $this.k19("Invalid escaped char '" + toString_1(currentChar) + "'");
  }
  $this.h15_1.d8(c);
  return currentPosition;
}
function appendHex($this, source, startPos) {
  if ((startPos + 4 | 0) >= charSequenceLength(source)) {
    $this.e15_1 = startPos;
    $this.d1f();
    if (($this.e15_1 + 4 | 0) >= charSequenceLength(source)) {
      $this.k19('Unexpected EOF during unicode escape');
    }
    return appendHex($this, source, $this.e15_1);
  }
  $this.h15_1.d8(numberToChar((((fromHexChar($this, source, startPos) << 12) + (fromHexChar($this, source, startPos + 1 | 0) << 8) | 0) + (fromHexChar($this, source, startPos + 2 | 0) << 4) | 0) + fromHexChar($this, source, startPos + 3 | 0) | 0));
  return startPos + 4 | 0;
}
function fromHexChar($this, source, currentPosition) {
  var character = charSequenceGet(source, currentPosition);
  var tmp;
  if (_Char___init__impl__6a9atx(48) <= character ? character <= _Char___init__impl__6a9atx(57) : false) {
    // Inline function 'kotlin.code' call
    var tmp_0 = Char__toInt_impl_vasixd(character);
    // Inline function 'kotlin.code' call
    var this_0 = _Char___init__impl__6a9atx(48);
    tmp = tmp_0 - Char__toInt_impl_vasixd(this_0) | 0;
  } else if (_Char___init__impl__6a9atx(97) <= character ? character <= _Char___init__impl__6a9atx(102) : false) {
    // Inline function 'kotlin.code' call
    var tmp_1 = Char__toInt_impl_vasixd(character);
    // Inline function 'kotlin.code' call
    var this_1 = _Char___init__impl__6a9atx(97);
    tmp = (tmp_1 - Char__toInt_impl_vasixd(this_1) | 0) + 10 | 0;
  } else if (_Char___init__impl__6a9atx(65) <= character ? character <= _Char___init__impl__6a9atx(70) : false) {
    // Inline function 'kotlin.code' call
    var tmp_2 = Char__toInt_impl_vasixd(character);
    // Inline function 'kotlin.code' call
    var this_2 = _Char___init__impl__6a9atx(65);
    tmp = (tmp_2 - Char__toInt_impl_vasixd(this_2) | 0) + 10 | 0;
  } else {
    $this.k19("Invalid toHexChar char '" + toString_1(character) + "' in unicode escape");
  }
  return tmp;
}
function consumeBoolean2($this, start) {
  var current = $this.c1f(start);
  if (current >= charSequenceLength($this.b1f()) || current === -1) {
    $this.k19('EOF');
  }
  // Inline function 'kotlin.code' call
  var tmp = $this.b1f();
  var _unary__edvuaz = current;
  current = _unary__edvuaz + 1 | 0;
  var this_0 = charSequenceGet(tmp, _unary__edvuaz);
  var tmp0_subject = Char__toInt_impl_vasixd(this_0) | 32;
  var tmp_0;
  // Inline function 'kotlin.code' call
  var this_1 = _Char___init__impl__6a9atx(116);
  if (tmp0_subject === Char__toInt_impl_vasixd(this_1)) {
    consumeBooleanLiteral($this, 'rue', current);
    tmp_0 = true;
  } else {
    // Inline function 'kotlin.code' call
    var this_2 = _Char___init__impl__6a9atx(102);
    if (tmp0_subject === Char__toInt_impl_vasixd(this_2)) {
      consumeBooleanLiteral($this, 'alse', current);
      tmp_0 = false;
    } else {
      $this.k19("Expected valid boolean literal prefix, but had '" + $this.p1a() + "'");
    }
  }
  return tmp_0;
}
function consumeBooleanLiteral($this, literalSuffix, current) {
  if ((charSequenceLength($this.b1f()) - current | 0) < literalSuffix.length) {
    $this.k19('Unexpected end of boolean literal');
  }
  var inductionVariable = 0;
  var last = charSequenceLength(literalSuffix) - 1 | 0;
  if (inductionVariable <= last)
    do {
      var i = inductionVariable;
      inductionVariable = inductionVariable + 1 | 0;
      var expected = charSequenceGet(literalSuffix, i);
      var actual = charSequenceGet($this.b1f(), current + i | 0);
      // Inline function 'kotlin.code' call
      var tmp = Char__toInt_impl_vasixd(expected);
      // Inline function 'kotlin.code' call
      if (!(tmp === (Char__toInt_impl_vasixd(actual) | 32))) {
        $this.k19("Expected valid boolean literal prefix, but had '" + $this.p1a() + "'");
      }
    }
     while (inductionVariable <= last);
  $this.e15_1 = current + literalSuffix.length | 0;
}
function consumeNumericLiteral$calculateExponent(exponentAccumulator, isExponentPositive) {
  var tmp;
  switch (isExponentPositive) {
    case false:
      // Inline function 'kotlin.math.pow' call

      var x = -exponentAccumulator.j3();
      tmp = Math.pow(10.0, x);
      break;
    case true:
      // Inline function 'kotlin.math.pow' call

      var x_0 = exponentAccumulator.j3();
      tmp = Math.pow(10.0, x_0);
      break;
    default:
      noWhenBranchMatchedException();
      break;
  }
  return tmp;
}
function AbstractJsonLexer() {
  this.e15_1 = 0;
  this.f15_1 = new JsonPath();
  this.g15_1 = null;
  this.h15_1 = StringBuilder_init_$Create$();
}
protoOf(AbstractJsonLexer).d1f = function () {
};
protoOf(AbstractJsonLexer).c1c = function () {
  var current = this.e1f();
  var source = this.b1f();
  if (current >= charSequenceLength(source) || current === -1)
    return false;
  if (charSequenceGet(source, current) === _Char___init__impl__6a9atx(44)) {
    this.e15_1 = this.e15_1 + 1 | 0;
    return true;
  }
  return false;
};
protoOf(AbstractJsonLexer).f1f = function (c) {
  return c === _Char___init__impl__6a9atx(125) || c === _Char___init__impl__6a9atx(93) || (c === _Char___init__impl__6a9atx(58) || c === _Char___init__impl__6a9atx(44)) ? false : true;
};
protoOf(AbstractJsonLexer).i15 = function () {
  var nextToken = this.r1a();
  if (!(nextToken === 10)) {
    this.k19('Expected EOF after parsing, but had ' + toString_1(charSequenceGet(this.b1f(), this.e15_1 - 1 | 0)) + ' instead');
  }
};
protoOf(AbstractJsonLexer).l1a = function (expected) {
  var token = this.r1a();
  if (!(token === expected)) {
    this.g1f(expected);
  }
  return token;
};
protoOf(AbstractJsonLexer).h1f = function (expected) {
  if (this.e15_1 > 0 && expected === _Char___init__impl__6a9atx(34)) {
    var tmp$ret$1;
    $l$block: {
      // Inline function 'kotlinx.serialization.json.internal.AbstractJsonLexer.withPositionRollback' call
      var snapshot = this.e15_1;
      try {
        // Inline function 'kotlinx.serialization.json.internal.AbstractJsonLexer.unexpectedToken.<anonymous>' call
        this.e15_1 = this.e15_1 - 1 | 0;
        tmp$ret$1 = this.p1a();
        break $l$block;
      }finally {
        this.e15_1 = snapshot;
      }
    }
    var inputLiteral = tmp$ret$1;
    if (inputLiteral === 'null') {
      this.j19("Expected string literal but 'null' literal was found", this.e15_1 - 1 | 0, "Use 'coerceInputValues = true' in 'Json {}' builder to coerce nulls if property has a default value.");
    }
  }
  this.g1f(charToTokenClass(expected));
};
protoOf(AbstractJsonLexer).i1f = function (expectedToken, wasConsumed) {
  var expected = tokenDescription(expectedToken);
  var position = wasConsumed ? this.e15_1 - 1 | 0 : this.e15_1;
  var s = this.e15_1 === charSequenceLength(this.b1f()) || position < 0 ? 'EOF' : toString_1(charSequenceGet(this.b1f(), position));
  this.k19('Expected ' + expected + ", but had '" + s + "' instead", position);
};
protoOf(AbstractJsonLexer).g1f = function (expectedToken, wasConsumed, $super) {
  wasConsumed = wasConsumed === VOID ? true : wasConsumed;
  return $super === VOID ? this.i1f(expectedToken, wasConsumed) : $super.i1f.call(this, expectedToken, wasConsumed);
};
protoOf(AbstractJsonLexer).m1a = function () {
  var source = this.b1f();
  var cpos = this.e15_1;
  $l$loop_0: while (true) {
    cpos = this.c1f(cpos);
    if (cpos === -1)
      break $l$loop_0;
    var ch = charSequenceGet(source, cpos);
    if (ch === _Char___init__impl__6a9atx(32) || ch === _Char___init__impl__6a9atx(10) || ch === _Char___init__impl__6a9atx(13) || ch === _Char___init__impl__6a9atx(9)) {
      cpos = cpos + 1 | 0;
      continue $l$loop_0;
    }
    this.e15_1 = cpos;
    return charToTokenClass(ch);
  }
  this.e15_1 = cpos;
  return 10;
};
protoOf(AbstractJsonLexer).d1c = function (doConsume) {
  var current = this.e1f();
  current = this.c1f(current);
  var len = charSequenceLength(this.b1f()) - current | 0;
  if (len < 4 || current === -1)
    return false;
  var inductionVariable = 0;
  if (inductionVariable <= 3)
    do {
      var i = inductionVariable;
      inductionVariable = inductionVariable + 1 | 0;
      if (!(charSequenceGet('null', i) === charSequenceGet(this.b1f(), current + i | 0)))
        return false;
    }
     while (inductionVariable <= 3);
  if (len > 4 && charToTokenClass(charSequenceGet(this.b1f(), current + 4 | 0)) === 0)
    return false;
  if (doConsume) {
    this.e15_1 = current + 4 | 0;
  }
  return true;
};
protoOf(AbstractJsonLexer).o1c = function (doConsume, $super) {
  doConsume = doConsume === VOID ? true : doConsume;
  return $super === VOID ? this.d1c(doConsume) : $super.d1c.call(this, doConsume);
};
protoOf(AbstractJsonLexer).e1c = function (isLenient) {
  var token = this.m1a();
  var tmp;
  if (isLenient) {
    if (!(token === 1) && !(token === 0))
      return null;
    tmp = this.p1a();
  } else {
    if (!(token === 1))
      return null;
    tmp = this.o1a();
  }
  var string = tmp;
  this.g15_1 = string;
  return string;
};
protoOf(AbstractJsonLexer).j1f = function () {
  this.g15_1 = null;
};
protoOf(AbstractJsonLexer).k1f = function (startPos, endPos) {
  // Inline function 'kotlin.text.substring' call
  var this_0 = this.b1f();
  return toString(charSequenceSubSequence(this_0, startPos, endPos));
};
protoOf(AbstractJsonLexer).o1a = function () {
  if (!(this.g15_1 == null)) {
    return takePeeked(this);
  }
  return this.h1c();
};
protoOf(AbstractJsonLexer).consumeString2 = function (source, startPosition, current) {
  var currentPosition = current;
  var lastPosition = startPosition;
  var char = charSequenceGet(source, currentPosition);
  var usedAppend = false;
  while (!(char === _Char___init__impl__6a9atx(34))) {
    if (char === _Char___init__impl__6a9atx(92)) {
      usedAppend = true;
      currentPosition = this.c1f(appendEscape(this, lastPosition, currentPosition));
      if (currentPosition === -1) {
        this.k19('Unexpected EOF', currentPosition);
      }
      lastPosition = currentPosition;
    } else {
      currentPosition = currentPosition + 1 | 0;
      if (currentPosition >= charSequenceLength(source)) {
        usedAppend = true;
        this.a1f(lastPosition, currentPosition);
        currentPosition = this.c1f(currentPosition);
        if (currentPosition === -1) {
          this.k19('Unexpected EOF', currentPosition);
        }
        lastPosition = currentPosition;
      }
    }
    char = charSequenceGet(source, currentPosition);
  }
  var tmp;
  if (!usedAppend) {
    tmp = this.k1f(lastPosition, currentPosition);
  } else {
    tmp = decodedString(this, lastPosition, currentPosition);
  }
  var string = tmp;
  this.e15_1 = currentPosition + 1 | 0;
  return string;
};
protoOf(AbstractJsonLexer).i1c = function () {
  var result = this.p1a();
  if (result === 'null' && wasUnquotedString(this)) {
    this.k19("Unexpected 'null' value instead of string literal");
  }
  return result;
};
protoOf(AbstractJsonLexer).p1a = function () {
  if (!(this.g15_1 == null)) {
    return takePeeked(this);
  }
  var current = this.e1f();
  if (current >= charSequenceLength(this.b1f()) || current === -1) {
    this.k19('EOF', current);
  }
  var token = charToTokenClass(charSequenceGet(this.b1f(), current));
  if (token === 1) {
    return this.o1a();
  }
  if (!(token === 0)) {
    this.k19('Expected beginning of the string, but got ' + toString_1(charSequenceGet(this.b1f(), current)));
  }
  var usedAppend = false;
  while (charToTokenClass(charSequenceGet(this.b1f(), current)) === 0) {
    current = current + 1 | 0;
    if (current >= charSequenceLength(this.b1f())) {
      usedAppend = true;
      this.a1f(this.e15_1, current);
      var eof = this.c1f(current);
      if (eof === -1) {
        this.e15_1 = current;
        return decodedString(this, 0, 0);
      } else {
        current = eof;
      }
    }
  }
  var tmp;
  if (!usedAppend) {
    tmp = this.k1f(this.e15_1, current);
  } else {
    tmp = decodedString(this, this.e15_1, current);
  }
  var result = tmp;
  this.e15_1 = current;
  return result;
};
protoOf(AbstractJsonLexer).a1f = function (fromIndex, toIndex) {
  this.h15_1.ua(this.b1f(), fromIndex, toIndex);
};
protoOf(AbstractJsonLexer).g1c = function (allowLenientStrings) {
  // Inline function 'kotlin.collections.mutableListOf' call
  var tokenStack = ArrayList_init_$Create$();
  var lastToken = this.m1a();
  if (!(lastToken === 8) && !(lastToken === 6)) {
    this.p1a();
    return Unit_instance;
  }
  $l$loop: while (true) {
    lastToken = this.m1a();
    if (lastToken === 1) {
      if (allowLenientStrings)
        this.p1a();
      else
        this.h1c();
      continue $l$loop;
    }
    var tmp0_subject = lastToken;
    if (tmp0_subject === 8 || tmp0_subject === 6) {
      tokenStack.h(lastToken);
    } else if (tmp0_subject === 9) {
      if (!(last(tokenStack) === 8))
        throw JsonDecodingException_0(this.e15_1, 'found ] instead of } at path: ' + this.f15_1.toString(), this.b1f());
      removeLast(tokenStack);
    } else if (tmp0_subject === 7) {
      if (!(last(tokenStack) === 6))
        throw JsonDecodingException_0(this.e15_1, 'found } instead of ] at path: ' + this.f15_1.toString(), this.b1f());
      removeLast(tokenStack);
    } else if (tmp0_subject === 10) {
      this.k19('Unexpected end of input due to malformed JSON during ignoring unknown keys');
    }
    this.r1a();
    if (tokenStack.p() === 0)
      return Unit_instance;
  }
};
protoOf(AbstractJsonLexer).toString = function () {
  return "JsonReader(source='" + toString(this.b1f()) + "', currentPosition=" + this.e15_1 + ')';
};
protoOf(AbstractJsonLexer).f1c = function (key) {
  var processed = this.k1f(0, this.e15_1);
  var lastIndexOf_0 = lastIndexOf(processed, key);
  this.j19("Encountered an unknown key '" + key + "'", lastIndexOf_0, "Use 'ignoreUnknownKeys = true' in 'Json {}' builder to ignore unknown keys.");
};
protoOf(AbstractJsonLexer).j19 = function (message, position, hint) {
  var tmp;
  // Inline function 'kotlin.text.isEmpty' call
  if (charSequenceLength(hint) === 0) {
    tmp = '';
  } else {
    tmp = '\n' + hint;
  }
  var hintMessage = tmp;
  throw JsonDecodingException_0(position, message + ' at path: ' + this.f15_1.x19() + hintMessage, this.b1f());
};
protoOf(AbstractJsonLexer).k19 = function (message, position, hint, $super) {
  position = position === VOID ? this.e15_1 : position;
  hint = hint === VOID ? '' : hint;
  return $super === VOID ? this.j19(message, position, hint) : $super.j19.call(this, message, position, hint);
};
protoOf(AbstractJsonLexer).i17 = function () {
  var current = this.e1f();
  current = this.c1f(current);
  if (current >= charSequenceLength(this.b1f()) || current === -1) {
    this.k19('EOF');
  }
  var tmp;
  if (charSequenceGet(this.b1f(), current) === _Char___init__impl__6a9atx(34)) {
    current = current + 1 | 0;
    if (current === charSequenceLength(this.b1f())) {
      this.k19('EOF');
    }
    tmp = true;
  } else {
    tmp = false;
  }
  var hasQuotation = tmp;
  var accumulator = new Long(0, 0);
  var exponentAccumulator = new Long(0, 0);
  var isNegative = false;
  var isExponentPositive = false;
  var hasExponent = false;
  var start = current;
  $l$loop_4: while (!(current === charSequenceLength(this.b1f()))) {
    var ch = charSequenceGet(this.b1f(), current);
    if ((ch === _Char___init__impl__6a9atx(101) || ch === _Char___init__impl__6a9atx(69)) && !hasExponent) {
      if (current === start) {
        this.k19('Unexpected symbol ' + toString_1(ch) + ' in numeric literal');
      }
      isExponentPositive = true;
      hasExponent = true;
      current = current + 1 | 0;
      continue $l$loop_4;
    }
    if (ch === _Char___init__impl__6a9atx(45) && hasExponent) {
      if (current === start) {
        this.k19("Unexpected symbol '-' in numeric literal");
      }
      isExponentPositive = false;
      current = current + 1 | 0;
      continue $l$loop_4;
    }
    if (ch === _Char___init__impl__6a9atx(43) && hasExponent) {
      if (current === start) {
        this.k19("Unexpected symbol '+' in numeric literal");
      }
      isExponentPositive = true;
      current = current + 1 | 0;
      continue $l$loop_4;
    }
    if (ch === _Char___init__impl__6a9atx(45)) {
      if (!(current === start)) {
        this.k19("Unexpected symbol '-' in numeric literal");
      }
      isNegative = true;
      current = current + 1 | 0;
      continue $l$loop_4;
    }
    var token = charToTokenClass(ch);
    if (!(token === 0))
      break $l$loop_4;
    current = current + 1 | 0;
    var digit = Char__minus_impl_a2frrh(ch, _Char___init__impl__6a9atx(48));
    if (!(0 <= digit ? digit <= 9 : false)) {
      this.k19("Unexpected symbol '" + toString_1(ch) + "' in numeric literal");
    }
    if (hasExponent) {
      // Inline function 'kotlin.Long.plus' call
      // Inline function 'kotlin.Long.times' call
      exponentAccumulator = exponentAccumulator.w2(toLong(10)).g(toLong(digit));
      continue $l$loop_4;
    }
    // Inline function 'kotlin.Long.minus' call
    // Inline function 'kotlin.Long.times' call
    accumulator = accumulator.w2(toLong(10)).v2(toLong(digit));
    if (accumulator.e1(new Long(0, 0)) > 0) {
      this.k19('Numeric value overflow');
    }
  }
  var hasChars = !(current === start);
  if (start === current || (isNegative && start === (current - 1 | 0))) {
    this.k19('Expected numeric literal');
  }
  if (hasQuotation) {
    if (!hasChars) {
      this.k19('EOF');
    }
    if (!(charSequenceGet(this.b1f(), current) === _Char___init__impl__6a9atx(34))) {
      this.k19('Expected closing quotation mark');
    }
    current = current + 1 | 0;
  }
  this.e15_1 = current;
  if (hasExponent) {
    var doubleAccumulator = accumulator.j3() * consumeNumericLiteral$calculateExponent(exponentAccumulator, isExponentPositive);
    if (doubleAccumulator > (new Long(-1, 2147483647)).j3() || doubleAccumulator < (new Long(0, -2147483648)).j3()) {
      this.k19('Numeric value overflow');
    }
    // Inline function 'kotlin.math.floor' call
    if (!(Math.floor(doubleAccumulator) === doubleAccumulator)) {
      this.k19("Can't convert " + doubleAccumulator + ' to Long');
    }
    accumulator = numberToLong(doubleAccumulator);
  }
  var tmp_0;
  if (isNegative) {
    tmp_0 = accumulator;
  } else if (!accumulator.equals(new Long(0, -2147483648))) {
    tmp_0 = accumulator.z2();
  } else {
    this.k19('Numeric value overflow');
  }
  return tmp_0;
};
protoOf(AbstractJsonLexer).p1c = function () {
  var current = this.e1f();
  if (current === charSequenceLength(this.b1f())) {
    this.k19('EOF');
  }
  var tmp;
  if (charSequenceGet(this.b1f(), current) === _Char___init__impl__6a9atx(34)) {
    current = current + 1 | 0;
    tmp = true;
  } else {
    tmp = false;
  }
  var hasQuotation = tmp;
  var result = consumeBoolean2(this, current);
  if (hasQuotation) {
    if (this.e15_1 === charSequenceLength(this.b1f())) {
      this.k19('EOF');
    }
    if (!(charSequenceGet(this.b1f(), this.e15_1) === _Char___init__impl__6a9atx(34))) {
      this.k19('Expected closing quotation mark');
    }
    this.e15_1 = this.e15_1 + 1 | 0;
  }
  return result;
};
function charToTokenClass(c) {
  var tmp;
  // Inline function 'kotlin.code' call
  if (Char__toInt_impl_vasixd(c) < 126) {
    var tmp_0 = CharMappings_getInstance().m1f_1;
    // Inline function 'kotlin.code' call
    tmp = tmp_0[Char__toInt_impl_vasixd(c)];
  } else {
    tmp = 0;
  }
  return tmp;
}
function tokenDescription(token) {
  return token === 1 ? "quotation mark '\"'" : token === 2 ? "string escape sequence '\\'" : token === 4 ? "comma ','" : token === 5 ? "colon ':'" : token === 6 ? "start of the object '{'" : token === 7 ? "end of the object '}'" : token === 8 ? "start of the array '['" : token === 9 ? "end of the array ']'" : token === 10 ? 'end of the input' : token === 127 ? 'invalid token' : 'valid token';
}
function escapeToChar(c) {
  return c < 117 ? CharMappings_getInstance().l1f_1[c] : _Char___init__impl__6a9atx(0);
}
function initEscape($this) {
  var inductionVariable = 0;
  if (inductionVariable <= 31)
    do {
      var i = inductionVariable;
      inductionVariable = inductionVariable + 1 | 0;
      initC2ESC($this, i, _Char___init__impl__6a9atx(117));
    }
     while (inductionVariable <= 31);
  initC2ESC($this, 8, _Char___init__impl__6a9atx(98));
  initC2ESC($this, 9, _Char___init__impl__6a9atx(116));
  initC2ESC($this, 10, _Char___init__impl__6a9atx(110));
  initC2ESC($this, 12, _Char___init__impl__6a9atx(102));
  initC2ESC($this, 13, _Char___init__impl__6a9atx(114));
  initC2ESC_0($this, _Char___init__impl__6a9atx(47), _Char___init__impl__6a9atx(47));
  initC2ESC_0($this, _Char___init__impl__6a9atx(34), _Char___init__impl__6a9atx(34));
  initC2ESC_0($this, _Char___init__impl__6a9atx(92), _Char___init__impl__6a9atx(92));
}
function initCharToToken($this) {
  var inductionVariable = 0;
  if (inductionVariable <= 32)
    do {
      var i = inductionVariable;
      inductionVariable = inductionVariable + 1 | 0;
      initC2TC($this, i, 127);
    }
     while (inductionVariable <= 32);
  initC2TC($this, 9, 3);
  initC2TC($this, 10, 3);
  initC2TC($this, 13, 3);
  initC2TC($this, 32, 3);
  initC2TC_0($this, _Char___init__impl__6a9atx(44), 4);
  initC2TC_0($this, _Char___init__impl__6a9atx(58), 5);
  initC2TC_0($this, _Char___init__impl__6a9atx(123), 6);
  initC2TC_0($this, _Char___init__impl__6a9atx(125), 7);
  initC2TC_0($this, _Char___init__impl__6a9atx(91), 8);
  initC2TC_0($this, _Char___init__impl__6a9atx(93), 9);
  initC2TC_0($this, _Char___init__impl__6a9atx(34), 1);
  initC2TC_0($this, _Char___init__impl__6a9atx(92), 2);
}
function initC2ESC($this, c, esc) {
  if (!(esc === _Char___init__impl__6a9atx(117))) {
    // Inline function 'kotlin.code' call
    var tmp$ret$0 = Char__toInt_impl_vasixd(esc);
    $this.l1f_1[tmp$ret$0] = numberToChar(c);
  }
}
function initC2ESC_0($this, c, esc) {
  // Inline function 'kotlin.code' call
  var tmp$ret$0 = Char__toInt_impl_vasixd(c);
  return initC2ESC($this, tmp$ret$0, esc);
}
function initC2TC($this, c, cl) {
  $this.m1f_1[c] = cl;
}
function initC2TC_0($this, c, cl) {
  // Inline function 'kotlin.code' call
  var tmp$ret$0 = Char__toInt_impl_vasixd(c);
  return initC2TC($this, tmp$ret$0, cl);
}
function CharMappings() {
  CharMappings_instance = this;
  this.l1f_1 = charArray(117);
  this.m1f_1 = new Int8Array(126);
  initEscape(this);
  initCharToToken(this);
}
var CharMappings_instance;
function CharMappings_getInstance() {
  if (CharMappings_instance == null)
    new CharMappings();
  return CharMappings_instance;
}
function StringJsonLexerWithComments(source) {
  StringJsonLexer.call(this, source);
}
protoOf(StringJsonLexerWithComments).r1a = function () {
  var source = this.b1f();
  var cpos = this.e1f();
  if (cpos >= source.length || cpos === -1)
    return 10;
  this.e15_1 = cpos + 1 | 0;
  return charToTokenClass(charSequenceGet(source, cpos));
};
protoOf(StringJsonLexerWithComments).n1a = function () {
  var current = this.e1f();
  if (current >= this.b1f().length || current === -1)
    return false;
  return this.f1f(charSequenceGet(this.b1f(), current));
};
protoOf(StringJsonLexerWithComments).b1c = function (expected) {
  var source = this.b1f();
  var current = this.e1f();
  if (current >= source.length || current === -1) {
    this.e15_1 = -1;
    this.h1f(expected);
  }
  var c = charSequenceGet(source, current);
  this.e15_1 = current + 1 | 0;
  if (c === expected)
    return Unit_instance;
  else {
    this.h1f(expected);
  }
};
protoOf(StringJsonLexerWithComments).m1a = function () {
  var source = this.b1f();
  var cpos = this.e1f();
  if (cpos >= source.length || cpos === -1)
    return 10;
  this.e15_1 = cpos;
  return charToTokenClass(charSequenceGet(source, cpos));
};
protoOf(StringJsonLexerWithComments).e1f = function () {
  var current = this.e15_1;
  if (current === -1)
    return current;
  var source = this.b1f();
  $l$loop_1: while (current < source.length) {
    var c = charSequenceGet(source, current);
    // Inline function 'kotlinx.serialization.json.internal.AbstractJsonLexer.isWs' call
    if (c === _Char___init__impl__6a9atx(32) || c === _Char___init__impl__6a9atx(10) || c === _Char___init__impl__6a9atx(13) || c === _Char___init__impl__6a9atx(9)) {
      current = current + 1 | 0;
      continue $l$loop_1;
    }
    if (c === _Char___init__impl__6a9atx(47) && (current + 1 | 0) < source.length) {
      var tmp0_subject = charSequenceGet(source, current + 1 | 0);
      if (tmp0_subject === _Char___init__impl__6a9atx(47)) {
        current = indexOf_0(source, _Char___init__impl__6a9atx(10), current + 2 | 0);
        if (current === -1) {
          current = source.length;
        } else {
          current = current + 1 | 0;
        }
        continue $l$loop_1;
      } else if (tmp0_subject === _Char___init__impl__6a9atx(42)) {
        current = indexOf(source, '*/', current + 2 | 0);
        if (current === -1) {
          this.e15_1 = source.length;
          this.k19('Expected end of the block comment: "*/", but had EOF instead');
        } else {
          current = current + 2 | 0;
        }
        continue $l$loop_1;
      }
    }
    break $l$loop_1;
  }
  this.e15_1 = current;
  return current;
};
function StringJsonLexer(source) {
  AbstractJsonLexer.call(this);
  this.w1f_1 = source;
}
protoOf(StringJsonLexer).b1f = function () {
  return this.w1f_1;
};
protoOf(StringJsonLexer).c1f = function (position) {
  return position < this.b1f().length ? position : -1;
};
protoOf(StringJsonLexer).r1a = function () {
  var source = this.b1f();
  var cpos = this.e15_1;
  $l$loop: while (!(cpos === -1) && cpos < source.length) {
    var _unary__edvuaz = cpos;
    cpos = _unary__edvuaz + 1 | 0;
    var c = charSequenceGet(source, _unary__edvuaz);
    // Inline function 'kotlinx.serialization.json.internal.AbstractJsonLexer.isWs' call
    if (c === _Char___init__impl__6a9atx(32) || c === _Char___init__impl__6a9atx(10) || c === _Char___init__impl__6a9atx(13) || c === _Char___init__impl__6a9atx(9))
      continue $l$loop;
    this.e15_1 = cpos;
    return charToTokenClass(c);
  }
  this.e15_1 = source.length;
  return 10;
};
protoOf(StringJsonLexer).n1a = function () {
  var current = this.e15_1;
  if (current === -1)
    return false;
  var source = this.b1f();
  $l$loop: while (current < source.length) {
    var c = charSequenceGet(source, current);
    // Inline function 'kotlinx.serialization.json.internal.AbstractJsonLexer.isWs' call
    if (c === _Char___init__impl__6a9atx(32) || c === _Char___init__impl__6a9atx(10) || c === _Char___init__impl__6a9atx(13) || c === _Char___init__impl__6a9atx(9)) {
      current = current + 1 | 0;
      continue $l$loop;
    }
    this.e15_1 = current;
    return this.f1f(c);
  }
  this.e15_1 = current;
  return false;
};
protoOf(StringJsonLexer).e1f = function () {
  var current = this.e15_1;
  if (current === -1)
    return current;
  var source = this.b1f();
  $l$loop: while (current < source.length) {
    var c = charSequenceGet(source, current);
    // Inline function 'kotlinx.serialization.json.internal.AbstractJsonLexer.isWs' call
    if (c === _Char___init__impl__6a9atx(32) || c === _Char___init__impl__6a9atx(10) || c === _Char___init__impl__6a9atx(13) || c === _Char___init__impl__6a9atx(9)) {
      current = current + 1 | 0;
    } else {
      break $l$loop;
    }
  }
  this.e15_1 = current;
  return current;
};
protoOf(StringJsonLexer).b1c = function (expected) {
  if (this.e15_1 === -1) {
    this.h1f(expected);
  }
  var source = this.b1f();
  var cpos = this.e15_1;
  $l$loop: while (cpos < source.length) {
    var _unary__edvuaz = cpos;
    cpos = _unary__edvuaz + 1 | 0;
    var c = charSequenceGet(source, _unary__edvuaz);
    // Inline function 'kotlinx.serialization.json.internal.AbstractJsonLexer.isWs' call
    if (c === _Char___init__impl__6a9atx(32) || c === _Char___init__impl__6a9atx(10) || c === _Char___init__impl__6a9atx(13) || c === _Char___init__impl__6a9atx(9))
      continue $l$loop;
    this.e15_1 = cpos;
    if (c === expected)
      return Unit_instance;
    this.h1f(expected);
  }
  this.e15_1 = -1;
  this.h1f(expected);
};
protoOf(StringJsonLexer).h1c = function () {
  this.b1c(_Char___init__impl__6a9atx(34));
  var current = this.e15_1;
  var closingQuote = indexOf_0(this.b1f(), _Char___init__impl__6a9atx(34), current);
  if (closingQuote === -1) {
    this.p1a();
    this.i1f(1, false);
  }
  var inductionVariable = current;
  if (inductionVariable < closingQuote)
    do {
      var i = inductionVariable;
      inductionVariable = inductionVariable + 1 | 0;
      if (charSequenceGet(this.b1f(), i) === _Char___init__impl__6a9atx(92)) {
        return this.consumeString2(this.b1f(), this.e15_1, i);
      }
    }
     while (inductionVariable < closingQuote);
  this.e15_1 = closingQuote + 1 | 0;
  // Inline function 'kotlin.text.substring' call
  // Inline function 'kotlin.js.asDynamic' call
  return this.b1f().substring(current, closingQuote);
};
protoOf(StringJsonLexer).j1c = function (keyToMatch, isLenient) {
  var positionSnapshot = this.e15_1;
  try {
    if (!(this.r1a() === 6))
      return null;
    var firstKey = this.e1c(isLenient);
    if (!(firstKey === keyToMatch))
      return null;
    this.j1f();
    if (!(this.r1a() === 5))
      return null;
    return this.e1c(isLenient);
  }finally {
    this.e15_1 = positionSnapshot;
    this.j1f();
  }
};
function StringJsonLexer_0(json, source) {
  return !json.o14_1.r16_1 ? new StringJsonLexer(source) : new StringJsonLexerWithComments(source);
}
function get_schemaCache(_this__u8e3s4) {
  return _this__u8e3s4.q14_1;
}
function JsonToStringWriter() {
  this.u14_1 = StringBuilder_init_$Create$_0(128);
}
protoOf(JsonToStringWriter).o18 = function (value) {
  this.u14_1.ya(value);
};
protoOf(JsonToStringWriter).i18 = function (char) {
  this.u14_1.d8(char);
};
protoOf(JsonToStringWriter).k18 = function (text) {
  this.u14_1.c8(text);
};
protoOf(JsonToStringWriter).u18 = function (text) {
  printQuoted(this.u14_1, text);
};
protoOf(JsonToStringWriter).v14 = function () {
  this.u14_1.bb();
};
protoOf(JsonToStringWriter).toString = function () {
  return this.u14_1.toString();
};
function createMapForCache(initialCapacity) {
  return HashMap_init_$Create$(initialCapacity);
}
//region block: post-declaration
protoOf(defer$1).nm = get_isNullable;
protoOf(defer$1).tm = get_isInline;
protoOf(defer$1).vm = get_annotations;
protoOf(PolymorphismValidator).h14 = contextual;
//endregion
//region block: init
Companion_instance = new Companion();
Companion_instance_0 = new Companion_0();
Companion_instance_1 = new Companion_1();
Companion_instance_2 = new Companion_2();
Tombstone_instance = new Tombstone();
//endregion
//region block: exports
export {
  Default_getInstance as Default_getInstance2o39jijms8bnj,
  JsonArray as JsonArray2urf8ey7u44sd,
  JsonObject as JsonObjectee06ihoeeiqj,
  JsonPrimitive as JsonPrimitive3ttzjh2ft5dnx,
  Json_0 as Jsonsmkyu9xjl7fv,
  get_doubleOrNull as get_doubleOrNull2fo14gjg922um,
  get_jsonObject as get_jsonObject2u4z2ch1uuca9,
};
//endregion

//# sourceMappingURL=kotlinx-serialization-kotlinx-serialization-json.mjs.map
